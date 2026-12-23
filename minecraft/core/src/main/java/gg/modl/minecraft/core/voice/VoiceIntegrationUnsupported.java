package gg.modl.minecraft.core.voice;

public final class VoiceIntegrationUnsupported extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public VoiceIntegrationUnsupported(String reason) {
        super(reason);
    }
}
