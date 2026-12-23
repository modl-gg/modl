package gg.modl.minecraft.features;

import gg.modl.minecraft.core.feature.FeatureStatus;
import gg.modl.minecraft.core.feature.ServerFeatureFacts;
import gg.modl.minecraft.core.voice.VoiceStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class FeatureStatusReport {
    private boolean replaysSupported;
    private boolean replaysActive;
    private int replayMemoryBudgetMb;
    private boolean anticheatIntegrationActive;
    private List<String> detectedAnticheats = new ArrayList<>();
    private @Nullable VoiceStatus voice;

    public void replays(boolean supported, boolean active, int memoryBudgetMb) {
        replaysSupported = supported;
        replaysActive = active;
        replayMemoryBudgetMb = supported ? memoryBudgetMb : 0;
    }

    public void anticheats(boolean active, List<String> detected) {
        anticheatIntegrationActive = active;
        detectedAnticheats = new ArrayList<>(detected);
    }

    public void voice(VoiceStatus status) {
        voice = status;
    }

    FeatureStatus toStatus() {
        return FeatureStatus.of(new ServerFeatureFacts(replaysSupported, replaysActive, anticheatIntegrationActive,
                detectedAnticheats, replayMemoryBudgetMb), voice);
    }
}
