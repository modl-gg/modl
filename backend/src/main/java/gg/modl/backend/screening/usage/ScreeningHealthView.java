package gg.modl.backend.screening.usage;

import gg.modl.backend.ai.capability.CapabilityLane;

public record ScreeningHealthView(CapabilityLane.LaneView lane, long linesToday, long tokensToday, long requestsToday) {
}
