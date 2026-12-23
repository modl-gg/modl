package gg.modl.backend.voice.data;

import java.time.Instant;

public record VoiceClipLabel(String clipId, int trackIndex, VoiceLabelVerdict verdict, String notes, String labelledBy,
                             Instant labelledAt) {
    public static final int MAX_NOTES = 2_000;
}
