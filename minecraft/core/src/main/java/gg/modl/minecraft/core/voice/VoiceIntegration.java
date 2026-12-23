package gg.modl.minecraft.core.voice;

import org.jspecify.annotations.Nullable;

public interface VoiceIntegration {
    VoicePluginType type();

    @Nullable String installedVersion();

    VoiceAttachment attach(VoiceHost host);
}
