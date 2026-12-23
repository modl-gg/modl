package gg.modl.backend.transcription.settings;

import org.jspecify.annotations.Nullable;

public record TranscriptionPrices(@Nullable Double perAudioMinute) {
    public static final TranscriptionPrices NONE = new TranscriptionPrices(null);
    public static final double MAX_PER_MINUTE = 1_000;

    public boolean valid() {
        return perAudioMinute == null
            || (Double.isFinite(perAudioMinute) && perAudioMinute >= 0 && perAudioMinute <= MAX_PER_MINUTE);
    }
}
