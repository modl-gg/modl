package gg.modl.minecraft.core.voice;

import java.util.Set;

public interface VoiceAttachment {
    Set<VoiceCapability> capabilities();

    void detach();
}
