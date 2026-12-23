package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ServerFeatureStatus;
import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record FeatureStatus(boolean replaysSupported, boolean replaysActive, boolean anticheatIntegrationActive,
                            List<String> detectedAnticheats, int replayMemoryBudgetMb, @Nullable VoiceFeatureStatus voice) {
    public FeatureStatus {
        detectedAnticheats = List.copyOf(detectedAnticheats);
    }

    public FeatureStatus(boolean replaysSupported, boolean replaysActive, boolean anticheatIntegrationActive,
                         List<String> detectedAnticheats, int replayMemoryBudgetMb) {
        this(replaysSupported, replaysActive, anticheatIntegrationActive, detectedAnticheats, replayMemoryBudgetMb, null);
    }

    static FeatureStatus of(ServerFeatureStatus reported) {
        return new FeatureStatus(reported.getReplaysSupported(), reported.getReplaysActive(),
            reported.getAnticheatIntegrationActive(), reported.getDetectedAnticheatsList(), reported.getReplayMemoryBudgetMb(),
            reported.hasVoice() ? reported.getVoice() : null);
    }

    public ServerFeatureStatus toProto() {
        ServerFeatureStatus.Builder status = ServerFeatureStatus.newBuilder()
            .setReplaysSupported(replaysSupported)
            .setReplaysActive(replaysActive)
            .setAnticheatIntegrationActive(anticheatIntegrationActive)
            .addAllDetectedAnticheats(detectedAnticheats)
            .setReplayMemoryBudgetMb(replayMemoryBudgetMb);
        if (voice != null) {
            status.setVoice(voice);
        }
        return status.build();
    }
}
