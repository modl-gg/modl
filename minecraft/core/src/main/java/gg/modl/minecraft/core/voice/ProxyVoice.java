package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.feature.FeatureSettingsTarget;
import gg.modl.minecraft.core.feature.FeatureStatus;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.VoiceSettings;

import java.util.Collections;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

public final class ProxyVoice implements FeatureSettingsTarget {
    private final VoiceRuntime runtime;

    public ProxyVoice(VoiceRuntime runtime) {
        this.runtime = runtime;
    }

    public static ProxyVoice create(VoiceIntegration integration, VoiceMuteRoster roster, Platform platform,
                                    BiPredicate<UUID, String> permissions, Supplier<LocaleManager> locale,
                                    Supplier<Optional<String>> panelUrl, PluginLogger logger) {
        return new ProxyVoice(VoiceRuntime.builder()
                .integrations(Collections.singletonList(integration))
                .roster(roster)
                .players(new PlatformVoicePlayers(platform, platform, permissions))
                .texts(new LocaleVoiceTexts(locale, panelUrl))
                .logger(logger)
                .build());
    }

    public void start() {
        runtime.start();
    }

    public void stop() {
        runtime.onStatusChange(null);
        runtime.stop();
    }

    public void playerJoined(UUID player) {
        runtime.playerJoined(player);
    }

    public void playerLeft(UUID player) {
        runtime.playerLeft(player);
    }

    public void refreshIntegrations() {
        runtime.refreshIntegrations();
    }

    @Override
    public void applyFeatureSettings(FeatureSettings settings) {
    }

    @Override
    public void applyVoiceSettings(VoiceSettings settings) {
        runtime.applySettings(settings);
    }

    @Override
    public FeatureStatus featureStatus() {
        return FeatureStatus.voiceOnly(runtime.status());
    }

    @Override
    public void reportStatusTo(Runnable statusChanged) {
        runtime.onStatusChange(statusChanged);
    }
}
