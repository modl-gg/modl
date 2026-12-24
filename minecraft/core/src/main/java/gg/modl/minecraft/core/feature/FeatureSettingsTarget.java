package gg.modl.minecraft.core.feature;

import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.VoiceSettings;

public interface FeatureSettingsTarget {
    void applyFeatureSettings(FeatureSettings settings);

    default void applyVoiceSettings(VoiceSettings settings) {
    }

    default void applyLiveSettings(LiveSettingsSummary settings) {
    }

    default void applyWatchList(LiveWatchListEvent watchList) {
    }

    FeatureStatus featureStatus();

    void reportStatusTo(Runnable statusChanged);
}
