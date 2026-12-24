package gg.modl.backend.transcription.usage;

import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.ai.capability.UsageBudget;
import gg.modl.backend.ai.capability.UsageBudgetDocument;
import gg.modl.backend.ai.capability.UsageCeiling;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageLedger;
import gg.modl.backend.ai.capability.UsageMetric;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.capability.UsageWindow;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.settings.LiveTranscriptionLimits;
import gg.modl.backend.transcription.settings.TranscriptionSettings;
import gg.modl.backend.transcription.settings.TranscriptionSettingsListener;
import gg.modl.backend.transcription.settings.TranscriptionSettingsStore;
import gg.modl.backend.transcription.settings.TranscriptionUsageLimits;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionUsage implements TranscriptionSettingsListener {
    private static final long SECONDS_PER_MINUTE = 60;

    private final UsageGuard<TranscriptionLane> guard;
    private final TranscriptionSettingsStore store;

    public TranscriptionUsage(SettingsDocumentService documents, UnitOfWork unitOfWork, TranscriptionSettingsStore store, Clock clock) {
        this.guard = new UsageGuard<>(TranscriptionLane.class,
            new UsageLedger(UsageBudgetDocument.TRANSCRIPTION_USAGE, documents, unitOfWork), clock);
        this.store = store;
    }

    public UsageGuard.Admission admit(TranscriptionLane lane, TranscriptionProviderDefinition provider, List<Long> requestMs) {
        return guard.admit(lane, budget(lane), charge(provider, requestMs));
    }

    public boolean exceedsLimits(TranscriptionLane lane, TranscriptionProviderDefinition provider, List<Long> requestMs) {
        long seconds = charge(provider, requestMs).seconds();
        return budget(lane).ceilings().stream().anyMatch(ceiling -> seconds > ceiling.limit());
    }

    private static UsageUnit.AudioSeconds charge(TranscriptionProviderDefinition provider, List<Long> requestMs) {
        return new UsageUnit.AudioSeconds(requestMs.stream()
            .mapToLong(submittedMs -> requestCharge(provider, submittedMs).seconds())
            .sum());
    }

    public static UsageUnit.AudioSeconds requestCharge(TranscriptionProviderDefinition provider, long submittedMs) {
        return new UsageUnit.AudioSeconds(billedSeconds(submittedMs, provider.limits().minimumBilledSeconds()));
    }

    public CapabilityLane.LaneView view(TranscriptionLane lane) {
        return guard.view(lane, budget(lane).concurrency());
    }

    public long secondsUsed(TranscriptionLane lane, UsageWindow window) {
        return guard.used(lane, UsageMetric.AUDIO_SECONDS, window);
    }

    public TranscriptionUsageSnapshot snapshot() {
        UsageGuard.Usage usage = guard.usage();
        return new TranscriptionUsageSnapshot(view(TranscriptionLane.REPORT),
            usage.used(TranscriptionLane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR),
            usage.used(TranscriptionLane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.DAY),
            usage.used(TranscriptionLane.LIVE, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR),
            usage.used(TranscriptionLane.LIVE, UsageMetric.AUDIO_SECONDS, UsageWindow.DAY));
    }

    public UsageBudget budget(TranscriptionLane lane) {
        TranscriptionSettings settings = store.current();
        return switch (lane) {
            case REPORT -> {
                TranscriptionUsageLimits limits = settings.effectiveLimits();
                yield budget(limits.concurrentJobs(), limits.minutesPerHour(), limits.minutesPerDay());
            }
            case LIVE -> {
                LiveTranscriptionLimits limits = settings.effectiveLiveLimits();
                yield budget(limits.concurrentJobs(), limits.minutesPerHour(), limits.minutesPerDay());
            }
        };
    }

    @Override
    public void transcriptionConnectionChanged() {
        guard.reset();
    }

    public static long billedSeconds(long submittedMs, int minimumSeconds) {
        long seconds = Math.ceilDiv(Math.max(0, submittedMs), 1000L);
        return Math.max(Math.max(1, minimumSeconds), seconds);
    }

    private static UsageBudget budget(int concurrency, int minutesPerHour, int minutesPerDay) {
        return new UsageBudget(concurrency, List.of(
            UsageCeiling.perHour(UsageMetric.AUDIO_SECONDS, minutesPerHour * SECONDS_PER_MINUTE),
            UsageCeiling.perDay(UsageMetric.AUDIO_SECONDS, minutesPerDay * SECONDS_PER_MINUTE)));
    }
}
