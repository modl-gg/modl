package gg.modl.backend.transcription.usage;

import gg.modl.backend.ai.capability.CapabilityLane;

public record TranscriptionUsageSnapshot(CapabilityLane.LaneView report, long reportSecondsThisHour, long reportSecondsToday,
                                         long liveSecondsThisHour, long liveSecondsToday) {
}
