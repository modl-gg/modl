package gg.modl.backend.screening.usage;

import gg.modl.backend.ai.capability.AiCapability;
import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.ai.capability.UsageBudget;
import gg.modl.backend.ai.capability.UsageCeiling;
import gg.modl.backend.ai.capability.UsageGuard;
import gg.modl.backend.ai.capability.UsageLedger;
import gg.modl.backend.ai.capability.UsageMetric;
import gg.modl.backend.ai.capability.UsageUnit;
import gg.modl.backend.ai.capability.UsageWindow;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.screening.settings.ScreenUsageLimits;
import gg.modl.backend.screening.settings.ScreeningSettingsListener;
import gg.modl.backend.screening.settings.ScreeningSettingsStore;
import gg.modl.backend.settings.service.SettingsDocumentService;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ScreeningUsage implements ScreeningSettingsListener {
    private final UsageGuard<ScreeningLane> guard;
    private final ScreeningSettingsStore store;

    public ScreeningUsage(SettingsDocumentService documents, UnitOfWork unitOfWork, ScreeningSettingsStore store, Clock clock) {
        this.guard = new UsageGuard<>(ScreeningLane.class, new UsageLedger(AiCapability.SCREENING.ledgerDocument(), documents, unitOfWork),
            clock);
        this.store = store;
    }

    public UsageGuard.Admission admit(UsageUnit.ScreenedLines charge) {
        return guard.admit(ScreeningLane.SCREENING, budget(), charge);
    }

    public ScreeningHealthView health() {
        UsageGuard.Usage usage = guard.usage();
        return new ScreeningHealthView(guard.view(ScreeningLane.SCREENING, budget().concurrency()),
            usage.used(ScreeningLane.SCREENING, UsageMetric.LINES, UsageWindow.DAY),
            usage.used(ScreeningLane.SCREENING, UsageMetric.TOKENS, UsageWindow.DAY),
            usage.used(ScreeningLane.SCREENING, UsageMetric.REQUESTS, UsageWindow.DAY));
    }

    public UsageBudget budget() {
        ScreenUsageLimits limits = store.current().effectiveLimits();
        return new UsageBudget(limits.concurrentCalls(), List.of(
            UsageCeiling.perDay(UsageMetric.LINES, limits.linesPerDay()),
            UsageCeiling.perDay(UsageMetric.TOKENS, limits.tokensPerDay())));
    }

    @Override
    public void screeningConnectionChanged() {
        guard.reset();
    }
}
