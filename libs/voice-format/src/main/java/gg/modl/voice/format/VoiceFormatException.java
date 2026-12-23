package gg.modl.voice.format;

import java.io.IOException;

public final class VoiceFormatException extends IOException {
    private static final long serialVersionUID = 1L;

    private final VoiceRefusal refusal;

    public VoiceFormatException(VoiceRefusal refusal) {
        super(refusal.text());
        this.refusal = refusal;
    }

    public VoiceFormatException(VoiceRefusal refusal, String detail) {
        super(refusal.text() + ": " + detail);
        this.refusal = refusal;
    }

    public VoiceRefusal refusal() {
        return refusal;
    }
}
