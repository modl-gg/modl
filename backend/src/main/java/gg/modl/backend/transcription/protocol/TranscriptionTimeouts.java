package gg.modl.backend.transcription.protocol;

import java.time.Duration;

public final class TranscriptionTimeouts {
    public static final Duration RESPONSE = Duration.ofMinutes(2);

    private TranscriptionTimeouts() {
    }
}
