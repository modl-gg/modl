package gg.modl.minecraft.core.feature;

import gg.modl.proto.modl.v1.VoiceSettings;

public interface FeatureSettingsTarget {
    void applyFeatureSettings(FeatureSettings settings);

    default void applyVoiceSettings(VoiceSettings settings) {
    }

    FeatureStatus featureStatus();

    void reportStatusTo(Runnable statusChanged);
}
