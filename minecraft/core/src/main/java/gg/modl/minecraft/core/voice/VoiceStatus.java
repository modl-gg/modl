package gg.modl.minecraft.core.voice;

import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import gg.modl.voice.settings.VoiceNumberSetting;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Value
public class VoiceStatus {
    static final int MAX_PLUGINS = 4;
    public static final VoiceStatus NONE = new VoiceStatus(Collections.<DetectedVoicePlugin>emptyList(), false, false, null);

    List<DetectedVoicePlugin> detected;
    boolean mutesActive;
    boolean nativeMuteIndicator;
    @Nullable DetectedVoicePlugin capturing;
    boolean evidenceActive;
    boolean liveVoiceActive;
    int memoryShareMb;
    boolean bufferShed;

    public VoiceStatus(List<DetectedVoicePlugin> detected, boolean mutesActive, boolean nativeMuteIndicator,
                       @Nullable DetectedVoicePlugin capturing) {
        this(detected, mutesActive, nativeMuteIndicator, capturing, false, false, 0, false);
    }

    private VoiceStatus(List<DetectedVoicePlugin> detected, boolean mutesActive, boolean nativeMuteIndicator,
                        @Nullable DetectedVoicePlugin capturing, boolean evidenceActive, boolean liveVoiceActive, int memoryShareMb,
                        boolean bufferShed) {
        List<DetectedVoicePlugin> kept = new ArrayList<>(detected.subList(0, Math.min(detected.size(), MAX_PLUGINS)));
        this.detected = Collections.unmodifiableList(kept);
        this.mutesActive = mutesActive;
        this.nativeMuteIndicator = nativeMuteIndicator;
        this.capturing = capturing;
        this.evidenceActive = evidenceActive;
        this.liveVoiceActive = liveVoiceActive;
        boolean buffering = evidenceActive || liveVoiceActive;
        this.memoryShareMb = buffering ? Math.max(0, Math.min(VoiceNumberSetting.MEMORY_SHARE_MB.max(), memoryShareMb)) : 0;
        this.bufferShed = buffering && bufferShed;
    }

    public VoiceStatus withBuffers(boolean evidence, boolean liveVoice, int shareMb, boolean shed) {
        return new VoiceStatus(detected, mutesActive, nativeMuteIndicator, capturing, evidence, liveVoice, shareMb, shed);
    }

    public VoiceFeatureStatus toProto() {
        VoiceFeatureStatus.Builder status = VoiceFeatureStatus.newBuilder()
                .setVoiceMutesActive(mutesActive)
                .setNativeMuteIndicator(nativeMuteIndicator)
                .setVoiceEvidenceActive(evidenceActive)
                .setLiveVoiceActive(liveVoiceActive)
                .setVoiceMemoryShareMb(memoryShareMb)
                .setVoiceBufferShed(bufferShed);
        for (DetectedVoicePlugin plugin : detected) {
            status.addDetectedVoicePlugins(plugin.toProto());
        }
        return status.build();
    }
}
