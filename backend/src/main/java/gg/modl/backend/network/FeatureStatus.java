package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ServerFeatureStatus;
import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record FeatureStatus(@Nullable ServerFeatureFacts serverFeatures, @Nullable VoiceFeatureStatus voice,
                            boolean chatLoggingEnabled) {
    static FeatureStatus of(ServerFeatureStatus reported) {
        return new FeatureStatus(reported.getServerFeaturesAbsent() ? null : ServerFeatureFacts.of(reported),
            reported.hasVoice() ? reported.getVoice() : null, reported.getChatLoggingEnabled());
    }

    public ServerFeatureStatus toProto() {
        ServerFeatureStatus.Builder status = ServerFeatureStatus.newBuilder();
        if (serverFeatures == null) {
            status.setServerFeaturesAbsent(true);
        } else {
            serverFeatures.writeTo(status);
        }
        if (voice != null) {
            status.setVoice(voice);
        }
        return status.setChatLoggingEnabled(chatLoggingEnabled).build();
    }

    public record ServerFeatureFacts(boolean replaysSupported, boolean replaysActive, boolean anticheatIntegrationActive,
                                     List<String> detectedAnticheats, int replayMemoryBudgetMb) {
        public ServerFeatureFacts {
            detectedAnticheats = List.copyOf(detectedAnticheats);
        }

        private static ServerFeatureFacts of(ServerFeatureStatus reported) {
            return new ServerFeatureFacts(reported.getReplaysSupported(), reported.getReplaysActive(),
                reported.getAnticheatIntegrationActive(), reported.getDetectedAnticheatsList(), reported.getReplayMemoryBudgetMb());
        }

        private void writeTo(ServerFeatureStatus.Builder status) {
            status.setReplaysSupported(replaysSupported)
                .setReplaysActive(replaysActive)
                .setAnticheatIntegrationActive(anticheatIntegrationActive)
                .addAllDetectedAnticheats(detectedAnticheats)
                .setReplayMemoryBudgetMb(replayMemoryBudgetMb);
        }
    }
}
