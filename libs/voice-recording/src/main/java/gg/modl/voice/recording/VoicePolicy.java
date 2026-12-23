package gg.modl.voice.recording;

import lombok.Builder;
import lombok.Value;

@Value
@Builder(toBuilder = true)
public class VoicePolicy {
    public static final int MIN_WINDOW_SECONDS = 30;
    public static final int MAX_WINDOW_SECONDS = 300;

    boolean evidenceEnabled;
    boolean bufferEveryone;
    int windowSeconds;

    public long windowMs() {
        return Math.max(MIN_WINDOW_SECONDS, Math.min(MAX_WINDOW_SECONDS, windowSeconds)) * 1000L;
    }

    boolean buffers(BufferRank rank) {
        return evidenceEnabled && (bufferEveryone || rank.compareTo(BufferRank.EVERYONE) > 0);
    }
}
