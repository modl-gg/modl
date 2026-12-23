package gg.modl.minecraft.core.voice;

import gg.modl.proto.modl.v1.VoicePluginKind;

public enum VoicePluginType {
    SIMPLE_VOICE_CHAT("Simple Voice Chat", VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT),
    PLASMO_VOICE("Plasmo Voice", VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE);

    private final String displayName;
    private final VoicePluginKind wire;

    VoicePluginType(String displayName, VoicePluginKind wire) {
        this.displayName = displayName;
        this.wire = wire;
    }

    public String displayName() {
        return displayName;
    }

    VoicePluginKind wire() {
        return wire;
    }
}
