package gg.modl.minecraft.core.voice;

import gg.modl.proto.modl.v1.VoicePlugin;
import lombok.Value;

@Value
public class DetectedVoicePlugin {
    static final int MAX_VERSION_LENGTH = 32;

    VoicePluginType type;
    String version;

    public DetectedVoicePlugin(VoicePluginType type, String version) {
        this.type = type;
        String trimmed = version.trim();
        this.version = trimmed.length() > MAX_VERSION_LENGTH ? trimmed.substring(0, MAX_VERSION_LENGTH) : trimmed;
    }

    public VoicePlugin toProto() {
        return VoicePlugin.newBuilder().setKind(type.wire()).setVersion(version).build();
    }

    public String describe() {
        return version.isEmpty() ? type.displayName() : type.displayName() + " " + version;
    }
}
