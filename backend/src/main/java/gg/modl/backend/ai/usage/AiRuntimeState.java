package gg.modl.backend.ai.usage;

import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.ai.capability.UsageBudget;
import gg.modl.backend.ai.capability.UsageBudgetDocument;
import gg.modl.backend.ai.capability.UsageCeiling;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageLedger;
import gg.modl.backend.ai.capability.UsageMetric;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.capability.UsageWindow;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiRuntime;
import gg.modl.backend.ai.model.AiRuntimeView;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.service.SettingsDocumentService;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class AiRuntimeState implements AiRuntime {
    static final Duration QUEUE_WAIT = Duration.ofMinutes(2);
    private static final UsageUnit ONE_CALL = new UsageUnit.CallsAndTokens(1, 0);

    private final UsageGuard<AiLane> guard;
    private final Duration queueWait;
    private final AtomicBoolean budgetWarned = new AtomicBoolean();

    @Autowired
    public AiRuntimeState(SettingsDocumentService documents, UnitOfWork unitOfWork, Clock clock) {
        this(new UsageLedger(UsageBudgetDocument.AI_USAGE, documents, unitOfWork, ChatUsageHistory::read), clock);
    }

    public AiRuntimeState(UsageLedger ledger, Clock clock) {
        this(ledger, clock, QUEUE_WAIT);
    }

    public AiRuntimeState(UsageLedger ledger, Clock clock, Duration queueWait) {
        this.guard = new UsageGuard<>(AiLane.class, ledger, clock);
        this.queueWait = queueWait;
    }

    public UsageGuard.Admission admit(AiUsageLimits limits) {
        return guard.admitMetered(AiLane.CHAT, new UsageBudget(limits.concurrentCalls(), queueWait, ceilings(limits)));
    }

    public boolean acceptsWork(AiUsageLimits limits) {
        if (guard.view(AiLane.CHAT, limits.concurrentCalls()).pausedUntil() != null) {
            return false;
        }
        UsageGuard.Usage usage = guard.usage();
        return ceilings(limits).stream()
            .allMatch(ceiling -> usage.used(AiLane.CHAT, ceiling.metric(), ceiling.window()) < ceiling.limit());
    }

    public Optional<AiFailureKind> meter(AiUsageLimits limits) {
        return guard.meter(AiLane.CHAT, ceilings(limits), ONE_CALL).map(UsageGuard::budgetFailure);
    }

    public void recordSuccess() {
        guard.succeeded(AiLane.CHAT);
        budgetWarned.set(false);
    }

    public void recordFailure(AiFailureKind kind) {
        if ((kind == AiFailureKind.HOURLY_BUDGET || kind == AiFailureKind.DAILY_BUDGET) && budgetWarned.compareAndSet(false, true)) {
            log.warn("AI analysis stopped: the {} AI request limit was reached", kind == AiFailureKind.DAILY_BUDGET ? "daily" : "hourly");
        }
        if (guard.failed(AiLane.CHAT, kind)) {
            log.warn("AI analysis paused until {} after a {} failure", guard.view(AiLane.CHAT, 1).pausedUntil(), kind);
        }
    }

    @Override
    public void reset() {
        guard.reset();
        budgetWarned.set(false);
    }

    @Override
    public AiRuntimeView view() {
        CapabilityLane.LaneView lane = guard.view(AiLane.CHAT, 1);
        UsageGuard.Usage usage = guard.usage();
        return new AiRuntimeView(lane.lastSuccessAt(), lane.lastFailure(), lane.lastFailureAt(), lane.pausedUntil(),
            Math.toIntExact(usage.used(AiLane.CHAT, UsageMetric.CALLS, UsageWindow.HOUR)),
            Math.toIntExact(usage.used(AiLane.CHAT, UsageMetric.CALLS, UsageWindow.DAY)));
    }

    private static List<UsageCeiling> ceilings(AiUsageLimits limits) {
        return List.of(UsageCeiling.perDay(UsageMetric.CALLS, limits.callsPerDay()),
            UsageCeiling.perHour(UsageMetric.CALLS, limits.callsPerHour()));
    }
}
