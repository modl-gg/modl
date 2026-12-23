package gg.modl.minecraft.core.voice;

public final class VoiceIntegrationNotReady extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public VoiceIntegrationNotReady(String reason) {
        super(reason);
    }
}
