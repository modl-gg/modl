package gg.modl.backend.ai.capability;

import java.util.List;

public record UsageBudget(int concurrency, List<UsageCeiling> ceilings) {
    public UsageBudget {
        ceilings = List.copyOf(ceilings);
    }
}
