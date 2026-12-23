package gg.modl.backend.voice.data;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record ValidatedVoiceClip(String sha256, int durationMs, int formatVersion, List<VoiceClipSpeaker> speakers,
                                 @Nullable String targetName) {
    public ValidatedVoiceClip {
        speakers = List.copyOf(speakers);
    }

    public int trackCount() {
        return speakers.size();
    }
}
