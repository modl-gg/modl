package gg.modl.minecraft.core.feature;

import gg.modl.proto.modl.v1.ServerFeatureStatus;
import lombok.Value;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Value
public class ServerFeatureFacts {
    static final int MAX_DETECTED = 8;
    public static final int MAX_NAME_LENGTH = 32;
    public static final ServerFeatureFacts NONE = new ServerFeatureFacts(false, false, false,
            Collections.<String>emptyList(), 0);

    boolean replaysSupported;
    boolean replaysActive;
    boolean anticheatIntegrationActive;
    List<String> detectedAnticheats;
    int replayMemoryBudgetMb;

    public ServerFeatureFacts(boolean replaysSupported, boolean replaysActive, boolean anticheatIntegrationActive,
                              List<String> detectedAnticheats, int replayMemoryBudgetMb) {
        this.replaysSupported = replaysSupported;
        this.replaysActive = replaysActive;
        this.anticheatIntegrationActive = anticheatIntegrationActive;
        this.detectedAnticheats = Collections.unmodifiableList(bounded(detectedAnticheats));
        this.replayMemoryBudgetMb = Math.max(0, replayMemoryBudgetMb);
    }

    void writeTo(ServerFeatureStatus.Builder status) {
        status.setReplaysSupported(replaysSupported)
                .setReplaysActive(replaysActive)
                .setAnticheatIntegrationActive(anticheatIntegrationActive)
                .addAllDetectedAnticheats(detectedAnticheats)
                .setReplayMemoryBudgetMb(replayMemoryBudgetMb);
    }

    private static List<String> bounded(List<String> names) {
        List<String> kept = new ArrayList<>();
        for (String name : names) {
            if (kept.size() >= MAX_DETECTED) break;
            if (!name.isEmpty() && name.length() <= MAX_NAME_LENGTH) kept.add(name);
        }
        return kept;
    }
}
