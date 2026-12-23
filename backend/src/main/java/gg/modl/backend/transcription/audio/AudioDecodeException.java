package gg.modl.backend.transcription.audio;

import gg.modl.backend.ai.model.AiFailureKind;

public final class AudioDecodeException extends Exception {
    private final AiFailureKind kind;

    public AudioDecodeException(AiFailureKind kind) {
        super(kind.name(), null, false, false);
        this.kind = kind;
    }

    public AiFailureKind kind() {
        return kind;
    }
}
