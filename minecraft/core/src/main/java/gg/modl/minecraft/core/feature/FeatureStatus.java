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
    public static final FeatureStatus WITHOUT_SERVER_FEATURES = new FeatureStatus(null, null, false);

    @Nullable ServerFeatureFacts serverFeatures;
    @Nullable VoiceStatus voice;
    boolean chatLoggingEnabled;

    public static FeatureStatus of(ServerFeatureFacts serverFeatures, @Nullable VoiceStatus voice) {
        return new FeatureStatus(serverFeatures, voice, false);
    }

    public static FeatureStatus voiceOnly(VoiceStatus voice) {
        return new FeatureStatus(null, voice, false);
    }

    public FeatureStatus withChatLogging(boolean enabled) {
        return new FeatureStatus(serverFeatures, voice, enabled);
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
        return status.setChatLoggingEnabled(chatLoggingEnabled).build();
    }
}
