package gg.modl.backend.livemoderation.budget;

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
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.settings.service.SettingsDocumentService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class LiveUsage {
    private final UsageGuard<LiveLane> guard;
    private final Clock clock;

    public LiveUsage(SettingsDocumentService documents, UnitOfWork unitOfWork, Clock clock) {
        this.guard = new UsageGuard<>(LiveLane.class, new UsageLedger(UsageBudgetDocument.LIVE_USAGE, documents, unitOfWork), clock);
        this.clock = clock;
    }

    public UsageGuard.Admission admit(LiveUsageLimits limits, long estimatedTokens) {
        return guard.admit(LiveLane.LIVE_ESCALATION, budget(limits), new UsageUnit.CallsAndTokens(1, estimatedTokens));
    }

    public BudgetShare share(LiveUsageLimits limits) {
        UsageGuard.Usage usage = guard.usage();
        Instant now = clock.instant();
        BudgetShare share = BudgetShare.NONE;
        for (UsageCeiling ceiling : budget(limits).ceilings()) {
            long used = usage.used(LiveLane.LIVE_ESCALATION, ceiling.metric(), ceiling.window());
            double fraction = ceiling.limit() <= 0 ? 1.0 : (double) used / ceiling.limit();
            if (fraction > share.fraction()) {
                share = new BudgetShare(fraction, UsageWindowEnds.endOf(ceiling.window(), now));
            }
        }
        return share;
    }

    public long callsToday() {
        return guard.used(LiveLane.LIVE_ESCALATION, UsageMetric.CALLS, UsageWindow.DAY);
    }

    public long tokensToday() {
        return guard.used(LiveLane.LIVE_ESCALATION, UsageMetric.TOKENS, UsageWindow.DAY);
    }

    public CapabilityLane.LaneView view(LiveUsageLimits limits) {
        return guard.view(LiveLane.LIVE_ESCALATION, limits.concurrentCalls());
    }

    private static UsageBudget budget(LiveUsageLimits limits) {
        return new UsageBudget(limits.concurrentCalls(), List.of(
            UsageCeiling.perHour(UsageMetric.CALLS, limits.callsPerHour()),
            UsageCeiling.perDay(UsageMetric.CALLS, limits.callsPerDay()),
            UsageCeiling.perDay(UsageMetric.TOKENS, limits.tokensPerDay())));
    }

    public record BudgetShare(double fraction, Instant resetsAt) {
        static final BudgetShare NONE = new BudgetShare(0, Instant.EPOCH);
    }
}
