package gg.modl.minecraft.features;

import gg.modl.minecraft.core.feature.FeatureSettings;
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

    default void reapply() {
    }

    default void playerJoined(UUID player) {
    }

    default void playerLeft(UUID player) {
    }

    void describe(FeatureStatusReport report);

    void stop();
}
