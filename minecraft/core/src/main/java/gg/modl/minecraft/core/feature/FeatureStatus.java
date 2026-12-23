package gg.modl.minecraft.core.feature;

import gg.modl.minecraft.core.voice.VoiceStatus;
import gg.modl.proto.modl.v1.ServerFeatureStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FeatureStatus {
    @Nullable ServerFeatureFacts serverFeatures;
    @Nullable VoiceStatus voice;

    public static FeatureStatus of(ServerFeatureFacts serverFeatures, @Nullable VoiceStatus voice) {
        return new FeatureStatus(serverFeatures, voice);
    }

    public static FeatureStatus voiceOnly(VoiceStatus voice) {
        return new FeatureStatus(null, voice);
    }

    ServerFeatureStatus toProto() {
        ServerFeatureStatus.Builder status = ServerFeatureStatus.newBuilder();
        ServerFeatureFacts facts = serverFeatures;
        if (facts == null) {
            status.setServerFeaturesAbsent(true);
        } else {
            facts.writeTo(status);
        }
        VoiceStatus reported = voice;
        if (reported != null) status.setVoice(reported.toProto());
        return status.build();
    }
}
