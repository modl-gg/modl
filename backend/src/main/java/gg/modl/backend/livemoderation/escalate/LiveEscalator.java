package gg.modl.backend.livemoderation.escalate;

import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.model.AiAttemptGate;
import gg.modl.backend.ai.model.AiCompleter;
import gg.modl.backend.ai.model.AiCompletionRequest;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiOutcome;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.prompt.ModerationSchema;
import gg.modl.backend.ai.service.AiAnalysisResponseParser;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.LiveUsage;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class LiveEscalator {
    static final int MAX_OUTPUT_TOKENS = 300;
    static final Duration DEADLINE = Duration.ofSeconds(30);
    private static final int CHARACTERS_PER_TOKEN = 4;

    private final LiveModelConnection connection;
    private final LiveUsage usage;
    private final AiCompleter completer;
    private final ModerationPromptBuilder promptBuilder;
    private final AiAnalysisResponseParser parser;
    private final LiveStats stats;
    private final Clock clock;

    public LiveEscalator(LiveModelConnection connection, LiveUsage usage, AiCompleter completer, ModerationPromptBuilder promptBuilder,
                         AiAnalysisResponseParser parser, LiveStats stats, Clock clock) {
        this.connection = connection;
        this.usage = usage;
        this.completer = completer;
        this.promptBuilder = promptBuilder;
        this.parser = parser;
        this.stats = stats;
        this.clock = clock;
    }

    public boolean available() {
        return connection.ready().isPresent();
    }

    public Optional<LiveVerdict> escalate(ReportEvidence evidence, List<AIPunishmentConfig> offered, LiveUsageLimits limits) {
        Optional<AiConnection> ready = connection.ready();
        if (ready.isEmpty() || offered.isEmpty() || !evidence.hasChat()) {
            return Optional.empty();
        }
        ModerationPromptBuilder.ModerationPrompt prompt = promptBuilder.buildModerationPrompt(evidence, offered);
        long characters = (long) prompt.systemInstruction().length() + prompt.userContent().length();
        long estimate = characters / CHARACTERS_PER_TOKEN + MAX_OUTPUT_TOKENS;
        UsageGuard.Admission admission = usage.admit(limits, estimate);
        if (admission.granted().isEmpty()) {
            log.debug("Live escalation skipped: {}", admission.refusal());
            return Optional.empty();
        }
        stats.add(LiveStats.Counter.ESCALATION_TOKENS, estimate);
        try (UsageGuard.Admitted admitted = admission.granted().get()) {
            AiCompletionRequest request = new AiCompletionRequest(prompt.systemInstruction(), prompt.userContent(),
                ModerationSchema.forTypes(prompt.typeIds()), MAX_OUTPUT_TOKENS);
            AiOutcome outcome = completer.complete(ready.get(), request, AiDeadline.after(DEADLINE), AiAttemptGate.UNMETERED);
            return switch (outcome) {
                case AiOutcome.Failed failed -> {
                    admitted.failed(failed.failure().kind());
                    log.info("Live escalation failed: provider {}, kind {}", ready.get().provider().id(), failed.failure().kind());
                    yield Optional.empty();
                }
                case AiOutcome.Completed completed -> {
                    Optional<ModerationVerdict> verdict = parser.parse(completed.text(), prompt.typeIds(), prompt.evidence(), clock.instant());
                    if (verdict.isEmpty()) {
                        admitted.failed(AiFailureKind.INVALID_RESPONSE);
                        yield Optional.empty();
                    }
                    admitted.succeeded();
                    yield Optional.of(new LiveVerdict(verdict.get(), prompt.evidence()));
                }
            };
        }
    }
}
