package gg.modl.backend.livemoderation;

import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.ai.connection.AiTokenPrices;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.livemoderation.budget.DegradationLadder;
import gg.modl.backend.livemoderation.budget.LadderState;
import gg.modl.backend.livemoderation.budget.LiveUsage;
import gg.modl.backend.livemoderation.budget.UsageWindowEnds;
import gg.modl.backend.livemoderation.episode.PendingFlags;
import gg.modl.backend.livemoderation.escalate.LiveModelConnection;
import gg.modl.backend.livemoderation.outcome.LiveCalibration;
import gg.modl.backend.livemoderation.outcome.Readiness;
import gg.modl.backend.livemoderation.outcome.ReadinessCalculator;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.OutcomeCounts;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.livemoderation.voice.LiveVoiceCoverage;
import gg.modl.backend.server.connection.ConnectedServer;
import gg.modl.backend.server.connection.ConnectedServersView;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class LiveModerationReports {
    private static final double TOKENS_PER_PRICE_UNIT = 1_000_000;
    private static final int HOURS_PER_DAY = 24;
    private static final long SECONDS_PER_MINUTE = 60;

    private final LiveModerationSettingsStore settings;
    private final LiveCalibration calibration;
    private final ReadinessCalculator readiness;
    private final PendingFlags pendingFlags;
    private final DegradationLadder ladder;
    private final LiveUsage usage;
    private final TranscriptionUsage transcriptionUsage;
    private final TranscriptionSettingsService transcription;
    private final LiveVoiceCoverage voiceCoverage;
    private final LiveStats stats;
    private final LiveModelConnection liveModel;
    private final AutomodEpisodeRepository episodes;
    private final ConnectedServersView servers;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public LiveModerationReports(LiveModerationSettingsStore settings, LiveCalibration calibration, ReadinessCalculator readiness,
                                 PendingFlags pendingFlags, DegradationLadder ladder, LiveUsage usage,
                                 TranscriptionUsage transcriptionUsage, TranscriptionSettingsService transcription,
                                 LiveVoiceCoverage voiceCoverage, LiveStats stats, LiveModelConnection liveModel,
                                 AutomodEpisodeRepository episodes, ConnectedServersView servers, UnitOfWork unitOfWork, Clock clock) {
        this.settings = settings;
        this.calibration = calibration;
        this.readiness = readiness;
        this.pendingFlags = pendingFlags;
        this.ladder = ladder;
        this.usage = usage;
        this.transcriptionUsage = transcriptionUsage;
        this.transcription = transcription;
        this.voiceCoverage = voiceCoverage;
        this.stats = stats;
        this.liveModel = liveModel;
        this.episodes = episodes;
        this.servers = servers;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public OutcomeReport outcomes() {
        LiveModerationSettings current = settings.current();
        String fingerprint = calibration.fingerprint(current);
        Map<String, OutcomeCounts> counts = readiness.counts(fingerprint);
        Map<String, Integer> pending = pendingFlags.snapshot();
        TreeSet<String> targets = new TreeSet<>(counts.keySet());
        targets.addAll(pending.keySet());
        current.outcomes().rules().forEach(rule -> targets.add(rule.outcomeTarget()));
        Map<String, OutcomeLine> lines = new TreeMap<>();
        for (String target : targets) {
            OutcomeCounts found = counts.getOrDefault(target, OutcomeCounts.NONE);
            lines.put(target, new OutcomeLine(Readiness.of(target, found.decided(), found.agreed()), pending.getOrDefault(target, 0)));
        }
        return new OutcomeReport(List.copyOf(lines.values()), fingerprint);
    }

    public Health health() {
        LiveModerationSettings current = settings.current();
        long lines = stats.lastHour(LiveStats.Counter.LINES);
        long screened = stats.lastHour(LiveStats.Counter.SCREENED_LINES);
        int ticketsToday = unitOfWork.read(() -> episodes.countTicketsOpenedSince(UsageWindowEnds.startOfDay(clock.instant())));
        boolean chatLogging = servers.connected().stream()
            .map(ConnectedServer::features)
            .anyMatch(features -> features != null && features.chatLoggingEnabled());
        return new Health(lines == 0 ? 0 : Math.min(1.0, (double) screened / lines), stats.lastHour(LiveStats.Counter.DROPPED_LINES),
            ladder.last(), usage.view(current.escalation().limits()), ticketsToday, chatLogging, voiceHealth(current));
    }

    private VoiceHealth voiceHealth(LiveModerationSettings current) {
        long spoken = stats.lastHour(LiveStats.Counter.VOICE_SPEECH_MS);
        long transcribed = stats.lastHour(LiveStats.Counter.VOICE_TRANSCRIBED_MS);
        boolean watchedOnly = current.voiceMode().processes() && current.voice().scope() == LiveVoiceScope.EVERYONE
            && voiceCoverage.effective() == LiveVoiceScope.WATCHED;
        return new VoiceHealth(spoken == 0 ? 0 : Math.min(1.0, (double) transcribed / spoken),
            stats.lastHour(LiveStats.Counter.DROPPED_SEGMENTS), stats.lastHour(LiveStats.Counter.DISRUPTIVE_MICROPHONES), watchedOnly,
            transcriptionUsage.view(TranscriptionLane.LIVE));
    }

    public Projection projection() {
        LiveStats.Window escalations = stats.measured(LiveStats.Counter.ESCALATIONS);
        LiveStats.Window screenedLines = stats.measured(LiveStats.Counter.SCREENED_LINES);
        LiveStats.Window screenedTokens = stats.measured(LiveStats.Counter.SCREENED_TOKENS);
        long inputTokens = stats.measured(LiveStats.Counter.ESCALATION_INPUT_TOKENS).perDay();
        long outputTokens = stats.measured(LiveStats.Counter.ESCALATION_OUTPUT_TOKENS).perDay();
        LiveStats.Window transcribedSeconds = stats.measured(LiveStats.Counter.VOICE_BILLED_SECONDS);
        long minutes = Math.ceilDiv(transcribedSeconds.perDay(), SECONDS_PER_MINUTE);
        int hours = Math.max(transcribedSeconds.hours(), Math.max(escalations.hours(), screenedLines.hours()));
        Double cost = total(liveModel.prices().flatMap(prices -> costOf(prices, inputTokens, outputTokens)), transcriptionCost(minutes));
        return new Projection(escalations.perDay(), screenedLines.perDay(), screenedTokens.perDay(), inputTokens + outputTokens,
            minutes, cost, (hours + HOURS_PER_DAY - 1) / HOURS_PER_DAY);
    }

    private Optional<Double> transcriptionCost(long minutes) {
        Double perMinute = transcription.settings().effectivePrices().perAudioMinute();
        return minutes == 0 || perMinute == null ? Optional.empty() : Optional.of(minutes * perMinute);
    }

    private static @Nullable Double total(Optional<Double> escalation, Optional<Double> transcribed) {
        if (escalation.isEmpty() && transcribed.isEmpty()) {
            return null;
        }
        return escalation.orElse(0.0) + transcribed.orElse(0.0);
    }

    private static Optional<Double> costOf(AiTokenPrices prices, long inputTokens, long outputTokens) {
        Double input = prices.inputPerMillionTokens();
        Double output = prices.outputPerMillionTokens();
        if (input == null || output == null) {
            return Optional.empty();
        }
        return Optional.of((inputTokens * input + outputTokens * output) / TOKENS_PER_PRICE_UNIT);
    }

    public record OutcomeLine(Readiness readiness, int pendingFlags) {
    }

    public record OutcomeReport(List<OutcomeLine> outcomes, String fingerprint) {
        public OutcomeReport {
            outcomes = List.copyOf(outcomes);
        }
    }

    public record Health(double screenedShare, long droppedLinesLastHour, LadderState ladder, CapabilityLane.LaneView escalationLane,
                         int automodTicketsToday, boolean chatLoggingAvailable, VoiceHealth voice) {
    }

    public record VoiceHealth(double transcribedShare, long droppedSegmentsLastHour, long disruptiveMicrophonesLastHour,
                              boolean watchedOnly, CapabilityLane.LaneView transcriptionLane) {
    }

    public record Projection(long escalationsPerDay, long screeningLinesPerDay, long screeningTokensPerDay, long escalationTokensPerDay,
                             long transcriptionMinutesPerDay, @Nullable Double costPerDay, int measuredDays) {
    }
}
