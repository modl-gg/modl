package gg.modl.backend.voice.repository;

import gg.modl.backend.voice.data.VoiceClipSpeaker;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record VoiceArchiveSwap(
    String clipId,
    String expectedStorageKey,
    String storageKey,
    long fileSize,
    String sha256,
    int durationMs,
    List<VoiceClipSpeaker> speakers,
    @Nullable Instant minimizedAt,
    @Nullable String forgottenRequester
) {
    public VoiceArchiveSwap {
        speakers = List.copyOf(speakers);
    }
}
