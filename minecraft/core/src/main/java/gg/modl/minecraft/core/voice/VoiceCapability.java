package gg.modl.minecraft.core.voice;

import org.jspecify.annotations.Nullable;

public enum VoiceCapability {
    MUTE("mutes"),
    NATIVE_MUTE_INDICATOR(null),
    CAPTURE("evidence"),
    AUDIENCE(null);

    private final @Nullable String consoleName;

    VoiceCapability(@Nullable String consoleName) {
        this.consoleName = consoleName;
    }

    @Nullable String consoleName() {
        return consoleName;
    }
}
