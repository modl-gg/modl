package gg.modl.minecraft.features;

import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.VoiceSettings;

import java.util.UUID;

public interface ServerFeatureModule {
    String name();

    default void start() {
    }

    default void apply(FeatureSettings previous, FeatureSettings next) {
    }

    default void applyVoice(VoiceSettings settings) {
    }

    default void applyLive(LiveSettingsSummary settings) {
    }

    default void applyWatchList(LiveWatchListEvent watchList) {
    }

    default void reapply() {
    }

    default void playerJoined(UUID player) {
    }

    default void playerLeft(UUID player) {
    }

    void describe(FeatureStatusReport report);

    void stop();
}
