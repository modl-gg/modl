package gg.modl.backend.livemoderation.budget;

import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.ai.capability.UsageBudget;
import gg.modl.backend.ai.capability.UsageBudgetDocument;
import gg.modl.backend.ai.capability.UsageCeiling;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageLedger;
import gg.modl.backend.ai.capability.UsageMetric;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.model.AiAttemptGate;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.settings.service.SettingsDocumentService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class LiveUsage {
    private static final UsageUnit ONE_CALL = new UsageUnit.CallsAndTokens(1, 0);

    private final UsageGuard<LiveLane> guard;
    private final Clock clock;

    public LiveUsage(SettingsDocumentService documents, UnitOfWork unitOfWork, Clock clock) {
        this.guard = new UsageGuard<>(LiveLane.class, new UsageLedger(UsageBudgetDocument.LIVE_USAGE, documents, unitOfWork), clock);
        this.clock = clock;
    }

    public UsageGuard.Admission admit(LiveUsageLimits limits, long estimatedTokens) {
        return guard.admit(LiveLane.LIVE_ESCALATION, budget(limits), new UsageUnit.CallsAndTokens(0, estimatedTokens));
    }

    public AiAttemptGate meteredSends(LiveUsageLimits limits) {
        return () -> guard.meter(LiveLane.LIVE_ESCALATION, callCeilings(limits), ONE_CALL).map(UsageGuard::budgetFailure);
    }

    public BudgetShare share(LiveUsageLimits limits) {
        UsageGuard.Usage usage = guard.usage();
        Instant now = clock.instant();
        BudgetShare share = BudgetShare.NONE;
        for (UsageCeiling ceiling : budget(limits).ceilings()) {
            long used = usage.used(LiveLane.LIVE_ESCALATION, ceiling.metric(), ceiling.window());
            double fraction = ceiling.limit() <= 0 ? 1.0 : (double) used / ceiling.limit();
            if (fraction > share.fraction()) {
                share = new BudgetShare(fraction, ceiling.window().endOf(now));
            }
        }
        return share;
    }

    public CapabilityLane.LaneView view(LiveUsageLimits limits) {
        return guard.view(LiveLane.LIVE_ESCALATION, limits.concurrentCalls());
    }

    private static UsageBudget budget(LiveUsageLimits limits) {
        List<UsageCeiling> ceilings = new ArrayList<>(callCeilings(limits));
        ceilings.add(UsageCeiling.perDay(UsageMetric.TOKENS, limits.tokensPerDay()));
        return new UsageBudget(limits.concurrentCalls(), ceilings);
    }

    private static List<UsageCeiling> callCeilings(LiveUsageLimits limits) {
        return List.of(UsageCeiling.perHour(UsageMetric.CALLS, limits.callsPerHour()),
            UsageCeiling.perDay(UsageMetric.CALLS, limits.callsPerDay()));
    }

    public record BudgetShare(double fraction, Instant resetsAt) {
        static final BudgetShare NONE = new BudgetShare(0, Instant.EPOCH);
    }
}
