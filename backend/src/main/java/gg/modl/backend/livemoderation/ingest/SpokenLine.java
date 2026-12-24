package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.ai.analysis.VoiceSegmentTrust;

public record SpokenLine(String clipId, String speakerUuid, String lineKey, long startMs, long endMs, VoiceSegmentTrust trust) {
}
