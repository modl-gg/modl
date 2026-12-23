package gg.modl.backend.transcription.protocol;

import java.util.List;

public record TranscriptionRequest(TranscriptionAudio audio, List<String> hints) {
    public TranscriptionRequest {
        hints = List.copyOf(hints);
    }
}
