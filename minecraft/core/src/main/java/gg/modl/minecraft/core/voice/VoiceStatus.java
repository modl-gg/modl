package gg.modl.minecraft.core.voice;

import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import lombok.Value;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Value
public class VoiceStatus {
    static final int MAX_PLUGINS = 4;
    static final int MAX_SHARE_MB = 512;
    public static final VoiceStatus NONE = new VoiceStatus(Collections.<DetectedVoicePlugin>emptyList(), false, false);

    List<DetectedVoicePlugin> detected;
    boolean mutesActive;
    boolean nativeMuteIndicator;
    boolean capture;
    boolean evidenceActive;
    int memoryShareMb;

    public VoiceStatus(List<DetectedVoicePlugin> detected, boolean mutesActive, boolean nativeMuteIndicator) {
        this(detected, mutesActive, nativeMuteIndicator, false, false, 0);
    }

    public VoiceStatus(List<DetectedVoicePlugin> detected, boolean mutesActive, boolean nativeMuteIndicator,
                       boolean capture) {
        this(detected, mutesActive, nativeMuteIndicator, capture, false, 0);
    }

    private VoiceStatus(List<DetectedVoicePlugin> detected, boolean mutesActive, boolean nativeMuteIndicator,
                        boolean capture, boolean evidenceActive, int memoryShareMb) {
        List<DetectedVoicePlugin> kept = new ArrayList<>(detected.subList(0, Math.min(detected.size(), MAX_PLUGINS)));
        this.detected = Collections.unmodifiableList(kept);
        this.mutesActive = mutesActive;
        this.nativeMuteIndicator = nativeMuteIndicator;
        this.capture = capture;
        this.evidenceActive = evidenceActive;
        this.memoryShareMb = Math.max(0, Math.min(MAX_SHARE_MB, memoryShareMb));
    }

    public VoiceStatus withEvidence(boolean active, int shareMb) {
        return new VoiceStatus(detected, mutesActive, nativeMuteIndicator, capture, capture && active, active ? shareMb : 0);
    }

    public VoiceFeatureStatus toProto() {
        VoiceFeatureStatus.Builder status = VoiceFeatureStatus.newBuilder()
                .setVoiceMutesActive(mutesActive)
                .setNativeMuteIndicator(nativeMuteIndicator)
                .setVoiceEvidenceActive(evidenceActive)
                .setVoiceMemoryShareMb(memoryShareMb);
        for (DetectedVoicePlugin plugin : detected) {
            status.addDetectedVoicePlugins(plugin.toProto());
        }
        return status.build();
    }
}
