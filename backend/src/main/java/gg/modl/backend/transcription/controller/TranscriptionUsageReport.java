package gg.modl.backend.transcription.controller;

import gg.modl.backend.ai.capability.CapabilityLane;
import gg.modl.backend.ai.capability.UsageWindow;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;

record TranscriptionUsageReport(CapabilityLane.LaneView report, long reportSecondsThisHour, long reportSecondsToday,
                                long liveSecondsThisHour, long liveSecondsToday) {
    static TranscriptionUsageReport of(TranscriptionUsage usage) {
        return new TranscriptionUsageReport(usage.view(TranscriptionLane.REPORT),
            usage.secondsUsed(TranscriptionLane.REPORT, UsageWindow.HOUR), usage.secondsUsed(TranscriptionLane.REPORT, UsageWindow.DAY),
            usage.secondsUsed(TranscriptionLane.LIVE, UsageWindow.HOUR), usage.secondsUsed(TranscriptionLane.LIVE, UsageWindow.DAY));
    }
}
