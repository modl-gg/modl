package gg.modl.backend.voice.data;

import java.util.List;

public record ValidatedVoiceClip(String sha256, int durationMs, int formatVersion, List<VoiceClipSpeaker> speakers) {
    public ValidatedVoiceClip {
        speakers = List.copyOf(speakers);
    }

    public int trackCount() {
        return speakers.size();
    }
}
