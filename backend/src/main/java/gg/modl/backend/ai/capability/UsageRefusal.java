package gg.modl.backend.ai.capability;

import java.time.Instant;

public record UsageRefusal(UsageCeiling ceiling, Instant resetsAt) {
}
