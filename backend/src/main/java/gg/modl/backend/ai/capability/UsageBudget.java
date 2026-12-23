package gg.modl.backend.ai.capability;

import java.time.Duration;
import java.util.List;

public record UsageBudget(int concurrency, Duration queueWait, List<UsageCeiling> ceilings) {
    public UsageBudget {
        ceilings = List.copyOf(ceilings);
    }

    public UsageBudget(int concurrency, List<UsageCeiling> ceilings) {
        this(concurrency, Duration.ZERO, ceilings);
    }
}
