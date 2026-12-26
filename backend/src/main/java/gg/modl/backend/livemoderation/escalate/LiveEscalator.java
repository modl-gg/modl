package gg.modl.backend.livemoderation.escalate;

import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageUnit;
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
import gg.modl.backend.ai.protocol.AiShapeMemory;
import gg.modl.backend.ai.service.AITicketAnalysisService;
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
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class LiveEscalator {
    public static final int MAX_EPISODES_PER_CALL = 5;
    static final int EXPECTED_ANSWER_TOKENS_PER_EPISODE = 300;
    static final Duration DEADLINE = Duration.ofSeconds(30);
    static final Duration REPORT_PRIORITY_WAIT = AITicketAnalysisService.ANALYSIS_DEADLINE.plusSeconds(10);
    private static final int CHARACTERS_PER_TOKEN = 4;
    private static final Set<AiFailureKind> CAUSED_BY_ONE_EPISODE =
        EnumSet.of(AiFailureKind.TRUNCATED, AiFailureKind.REFUSED, AiFailureKind.FILTERED);

    private final LiveModelConnection connection;
    private final LiveUsage usage;
    private final AiCompleter completer;
    private final AiShapeMemory shapeMemory;
    private final ModerationPromptBuilder promptBuilder;
    private final AiAnalysisResponseParser parser;
    private final ReportAnalysisPriority reportPriority;
    private final LiveStats stats;
    private final Clock clock;

    public LiveEscalator(LiveModelConnection connection, LiveUsage usage, AiCompleter completer, AiShapeMemory shapeMemory,
                         ModerationPromptBuilder promptBuilder, AiAnalysisResponseParser parser, ReportAnalysisPriority reportPriority,
                         LiveStats stats, Clock clock) {
        this.connection = connection;
        this.usage = usage;
        this.completer = completer;
        this.shapeMemory = shapeMemory;
        this.promptBuilder = promptBuilder;
        this.parser = parser;
        this.reportPriority = reportPriority;
        this.stats = stats;
        this.clock = clock;
    }

    public boolean available() {
        return connection.ready().isPresent();
    }

    public boolean awaitReports() {
        try {
            reportPriority.awaitOpenClaims(REPORT_PRIORITY_WAIT);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public List<Optional<LiveVerdict>> escalate(List<ReportEvidence> episodes, List<AIPunishmentConfig> offered,
                                                LiveUsageLimits limits) {
        if (episodes.size() > MAX_EPISODES_PER_CALL) {
            throw new IllegalArgumentException("At most " + MAX_EPISODES_PER_CALL + " episodes go into one call");
        }
        Optional<AiConnection> ready = connection.ready();
        if (ready.isEmpty() || offered.isEmpty() || episodes.isEmpty() || episodes.stream().allMatch(ReportEvidence::isEmpty)) {
            return unanswered(episodes.size());
        }
        Sends sends = new Sends(usage.meteredSends(limits));
        Escalation escalation = new Escalation(ready.get(), offered, limits, sends);
        Answer answer = ask(escalation, episodes, AiDeadline.after(DEADLINE));
        List<Optional<LiveVerdict>> verdicts = episodes.size() > 1 && answer.failure() != null
            && CAUSED_BY_ONE_EPISODE.contains(answer.failure()) ? askEachAlone(escalation, episodes) : answer.verdicts();
        if (sends.any()) {
            stats.add(LiveStats.Counter.ESCALATIONS, episodes.size());
        }
        return verdicts;
    }

    private List<Optional<LiveVerdict>> askEachAlone(Escalation escalation, List<ReportEvidence> episodes) {
        AiDeadline deadline = AiDeadline.after(DEADLINE);
        List<Optional<LiveVerdict>> verdicts = new ArrayList<>(unanswered(episodes.size()));
        for (int index = 0; index < episodes.size() && !deadline.expired(); index++) {
            if (episodes.get(index).isEmpty()) {
                continue;
            }
            Answer answer = ask(escalation, List.of(episodes.get(index)), deadline);
            if (answer.failure() != null && answer.failure().breakerEffect() == AiFailureKind.BreakerEffect.SKIP) {
                break;
            }
            verdicts.set(index, answer.verdicts().getFirst());
        }
        return verdicts;
    }

    private Answer ask(Escalation escalation, List<ReportEvidence> episodes, AiDeadline deadline) {
        AiConnection model = escalation.connection();
        ModerationPromptBuilder.EpisodesPrompt prompt = promptBuilder.buildEpisodesPrompt(episodes, escalation.offered());
        long characters = (long) prompt.systemInstruction().length() + prompt.userContent().length();
        long inputTokens = characters / CHARACTERS_PER_TOKEN;
        long estimate = inputTokens + (long) EXPECTED_ANSWER_TOKENS_PER_EPISODE * episodes.size();
        UsageGuard.Admission admission = usage.admit(escalation.limits(), estimate);
        if (admission.granted().isEmpty()) {
            log.debug("Live escalation skipped: {}", admission.refusal());
            return Answer.failed(episodes.size(), admission.refusal() == null ? AiFailureKind.BUSY : admission.refusal());
        }
        int maxOutputTokens = connection.maxOutputTokens();
        AiCompletionRequest request = new AiCompletionRequest(prompt.systemInstruction(), prompt.userContent(),
            ModerationSchema.forEpisodes(prompt.typeIds(), prompt.episodeIds()), maxOutputTokens);
        try (UsageGuard.Admitted admitted = admission.granted().get()) {
            AiOutcome outcome = completer.complete(model, request, deadline, escalation.sends());
            AiTokenUsage spent = spent(outcome, inputTokens, maxOutputTokens);
            UsageUnit actual = new UsageUnit.CallsAndTokens(0, spent.inputTokens() + spent.outputTokens());
            admitted.settle(actual);
            stats.add(LiveStats.Counter.ESCALATION_INPUT_TOKENS, spent.inputTokens());
            stats.add(LiveStats.Counter.ESCALATION_OUTPUT_TOKENS, spent.outputTokens());
            return switch (outcome) {
                case AiOutcome.Failed failed -> {
                    AiFailureKind kind = failed.failure().kind();
                    admitted.failed(kind, actual);
                    log.info("Live escalation failed: provider {}, kind {}", model.provider().id(), kind);
                    yield Answer.failed(episodes.size(), kind);
                }
                case AiOutcome.Completed completed -> {
                    Map<String, ModerationVerdict> verdicts = parser.parseEpisodes(completed.text(), prompt.typeIds(), prompt.episodes(),
                        clock.instant());
                    if (verdicts.isEmpty()) {
                        admitted.failed(AiFailureKind.INVALID_RESPONSE, actual);
                        yield Answer.failed(episodes.size(), AiFailureKind.INVALID_RESPONSE);
                    }
                    admitted.succeeded();
                    shapeMemory.remember(model, completed.shape(), clock.instant());
                    yield new Answer(aligned(prompt, verdicts), null);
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
                if (!kind.answered()) {
                    yield new AiTokenUsage(0, 0);
                }
                yield new AiTokenUsage(estimatedInputTokens, kind == AiFailureKind.TRUNCATED ? maxOutputTokens : 0);
            }
        };
    }

    private static List<Optional<LiveVerdict>> unanswered(int episodes) {
        return Collections.nCopies(episodes, Optional.empty());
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

    private record Escalation(AiConnection connection, List<AIPunishmentConfig> offered, LiveUsageLimits limits, Sends sends) {
    }

    private record Answer(List<Optional<LiveVerdict>> verdicts, @Nullable AiFailureKind failure) {
        static Answer failed(int episodes, AiFailureKind kind) {
            return new Answer(unanswered(episodes), kind);
        }
    }

    private static final class Sends implements AiAttemptGate {
        private final AiAttemptGate metered;
        private boolean admittedAny;

        private Sends(AiAttemptGate metered) {
            this.metered = metered;
        }

        @Override
        public Optional<AiFailureKind> admit() {
            Optional<AiFailureKind> refused = metered.admit();
            admittedAny |= refused.isEmpty();
            return refused;
        }

        private boolean any() {
            return admittedAny;
        }
    }
}
