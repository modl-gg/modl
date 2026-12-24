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
import gg.modl.backend.ai.model.AiTokenUsage;
import gg.modl.backend.ai.prompt.ModerationPromptBuilder;
import gg.modl.backend.ai.prompt.ModerationSchema;
import gg.modl.backend.ai.service.AiAnalysisResponseParser;
import gg.modl.backend.ai.usage.ReportAnalysisPriority;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.budget.LiveUsage;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.settings.data.AIModerationSettings.AIPunishmentConfig;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class LiveEscalator {
    public static final int MAX_EPISODES_PER_CALL = 5;
    static final int MAX_OUTPUT_TOKENS_PER_EPISODE = 300;
    static final Duration DEADLINE = Duration.ofSeconds(30);
    static final Duration REPORT_PRIORITY_WAIT = Duration.ofSeconds(30);
    private static final int CHARACTERS_PER_TOKEN = 4;
    private static final Set<AiFailureKind> ANSWERED_FAILURES =
        EnumSet.of(AiFailureKind.INVALID_RESPONSE, AiFailureKind.TRUNCATED, AiFailureKind.REFUSED, AiFailureKind.FILTERED);

    private final LiveModelConnection connection;
    private final LiveUsage usage;
    private final AiCompleter completer;
    private final ModerationPromptBuilder promptBuilder;
    private final AiAnalysisResponseParser parser;
    private final ReportAnalysisPriority reportPriority;
    private final LiveStats stats;
    private final Clock clock;

    public LiveEscalator(LiveModelConnection connection, LiveUsage usage, AiCompleter completer, ModerationPromptBuilder promptBuilder,
                         AiAnalysisResponseParser parser, ReportAnalysisPriority reportPriority, LiveStats stats, Clock clock) {
        this.connection = connection;
        this.usage = usage;
        this.completer = completer;
        this.promptBuilder = promptBuilder;
        this.parser = parser;
        this.reportPriority = reportPriority;
        this.stats = stats;
        this.clock = clock;
    }

    public boolean available() {
        return connection.ready().isPresent();
    }

    public List<Optional<LiveVerdict>> escalate(List<ReportEvidence> episodes, List<AIPunishmentConfig> offered,
                                                LiveUsageLimits limits) {
        if (episodes.size() > MAX_EPISODES_PER_CALL) {
            throw new IllegalArgumentException("At most " + MAX_EPISODES_PER_CALL + " episodes go into one call");
        }
        List<Optional<LiveVerdict>> none = Collections.nCopies(episodes.size(), Optional.empty());
        Optional<AiConnection> ready = connection.ready();
        if (ready.isEmpty() || offered.isEmpty() || episodes.isEmpty() || episodes.stream().allMatch(episode -> episode.lines().isEmpty())) {
            return none;
        }
        if (!reportsYielded()) {
            log.debug("Live escalation skipped: report analysis kept the provider busy");
            return none;
        }
        ModerationPromptBuilder.EpisodesPrompt prompt = promptBuilder.buildEpisodesPrompt(episodes, offered);
        int maxOutputTokens = MAX_OUTPUT_TOKENS_PER_EPISODE * episodes.size();
        long characters = (long) prompt.systemInstruction().length() + prompt.userContent().length();
        long inputTokens = characters / CHARACTERS_PER_TOKEN;
        long estimate = inputTokens + maxOutputTokens;
        UsageGuard.Admission admission = usage.admit(limits, estimate);
        if (admission.granted().isEmpty()) {
            log.debug("Live escalation skipped: {}", admission.refusal());
            return none;
        }
        stats.add(LiveStats.Counter.ESCALATIONS, episodes.size());
        try (UsageGuard.Admitted admitted = admission.granted().get()) {
            AiCompletionRequest request = new AiCompletionRequest(prompt.systemInstruction(), prompt.userContent(),
                ModerationSchema.forEpisodes(prompt.typeIds(), prompt.episodeIds()), maxOutputTokens);
            AiOutcome outcome = completer.complete(ready.get(), request, AiDeadline.after(DEADLINE), AiAttemptGate.UNMETERED);
            AiTokenUsage spent = spent(outcome, inputTokens, maxOutputTokens);
            stats.add(LiveStats.Counter.ESCALATION_INPUT_TOKENS, spent.inputTokens());
            stats.add(LiveStats.Counter.ESCALATION_OUTPUT_TOKENS, spent.outputTokens());
            return switch (outcome) {
                case AiOutcome.Failed failed -> {
                    admitted.failed(failed.failure().kind());
                    log.info("Live escalation failed: provider {}, kind {}", ready.get().provider().id(), failed.failure().kind());
                    yield none;
                }
                case AiOutcome.Completed completed -> {
                    Map<String, ModerationVerdict> verdicts = parser.parseEpisodes(completed.text(), prompt.typeIds(), prompt.episodes(),
                        clock.instant());
                    if (verdicts.isEmpty()) {
                        admitted.failed(AiFailureKind.INVALID_RESPONSE);
                        yield none;
                    }
                    admitted.succeeded();
                    yield aligned(prompt, verdicts);
                }
            };
        }
    }

    static AiTokenUsage spent(AiOutcome outcome, long estimatedInputTokens, int maxOutputTokens) {
        return switch (outcome) {
            case AiOutcome.Completed completed -> {
                AiTokenUsage reported = completed.usage();
                yield reported != null ? reported
                    : new AiTokenUsage(estimatedInputTokens, completed.text().length() / CHARACTERS_PER_TOKEN);
            }
            case AiOutcome.Failed failed -> {
                AiFailureKind kind = failed.failure().kind();
                if (!ANSWERED_FAILURES.contains(kind)) {
                    yield new AiTokenUsage(0, 0);
                }
                yield new AiTokenUsage(estimatedInputTokens, kind == AiFailureKind.TRUNCATED ? maxOutputTokens : 0);
            }
        };
    }

    private boolean reportsYielded() {
        try {
            return reportPriority.awaitIdle(REPORT_PRIORITY_WAIT);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static List<Optional<LiveVerdict>> aligned(ModerationPromptBuilder.EpisodesPrompt prompt,
                                                       Map<String, ModerationVerdict> verdicts) {
        List<Optional<LiveVerdict>> aligned = new ArrayList<>();
        for (Map.Entry<String, ReportEvidence> episode : prompt.episodes().entrySet()) {
            ModerationVerdict verdict = verdicts.get(episode.getKey());
            aligned.add(verdict == null ? Optional.empty() : Optional.of(new LiveVerdict(verdict, episode.getValue())));
        }
        return aligned;
    }
}
