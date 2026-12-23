package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.voice.VoiceRuntime;
import gg.modl.minecraft.features.FeatureStatusReport;
import gg.modl.minecraft.features.ServerFeatureModule;
import gg.modl.proto.modl.v1.VoiceSettings;

import java.util.UUID;

public final class VoiceFeatureModule implements ServerFeatureModule {
    private final VoiceRuntime runtime;
    private final Runnable statusChanged;

    public VoiceFeatureModule(VoiceRuntime runtime, Runnable statusChanged) {
        this.runtime = runtime;
        this.statusChanged = statusChanged;
    }

    @Override
    public String name() {
        return "voice";
    }

    @Override
    public void start() {
        runtime.onStatusChange(statusChanged);
        runtime.start();
    }

    @Override
    public void applyVoice(VoiceSettings settings) {
        runtime.applySettings(settings);
    }

    @Override
    public void reapply() {
        runtime.refreshIntegrations();
    }

    @Override
    public void playerJoined(UUID player) {
        runtime.playerJoined(player);
    }

    @Override
    public void playerLeft(UUID player) {
        runtime.playerLeft(player);
    }

    @Override
    public void describe(FeatureStatusReport report) {
        report.voice(runtime.status());
    }

    @Override
    public void stop() {
        runtime.onStatusChange(null);
        runtime.stop();
    }

    public VoiceRuntime runtime() {
        return runtime;
    }
}
