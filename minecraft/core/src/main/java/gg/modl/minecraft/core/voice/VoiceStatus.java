package gg.modl.minecraft.core.voice;

import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import gg.modl.proto.modl.v1.VoicePlugin;
import lombok.Value;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Value
public class VoiceStatus {
    static final int MAX_PLUGINS = 4;
    public static final VoiceStatus NONE = new VoiceStatus(Collections.<DetectedVoicePlugin>emptyList(), false, false);

    List<DetectedVoicePlugin> detected;
    boolean mutesActive;
    boolean nativeMuteIndicator;

    public VoiceStatus(List<DetectedVoicePlugin> detected, boolean mutesActive, boolean nativeMuteIndicator) {
        List<DetectedVoicePlugin> kept = new ArrayList<>(detected.subList(0, Math.min(detected.size(), MAX_PLUGINS)));
        this.detected = Collections.unmodifiableList(kept);
        this.mutesActive = mutesActive;
        this.nativeMuteIndicator = nativeMuteIndicator;
    }

    public VoiceFeatureStatus toProto() {
        VoiceFeatureStatus.Builder status = VoiceFeatureStatus.newBuilder()
                .setVoiceMutesActive(mutesActive)
                .setNativeMuteIndicator(nativeMuteIndicator);
        for (DetectedVoicePlugin plugin : detected) {
            status.addDetectedVoicePlugins(VoicePlugin.newBuilder()
                    .setKind(plugin.getType().wire())
                    .setVersion(plugin.getVersion()));
        }
        return status.build();
    }
}
