package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.VoiceRuntime;
import gg.modl.minecraft.features.FeatureStatusReport;
import gg.modl.minecraft.features.ServerFeatureModule;
import gg.modl.minecraft.features.voice.evidence.VoiceEvidenceHost;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.VoiceSettings;

import java.util.UUID;
import java.util.function.Predicate;

public final class VoiceFeatureModule implements ServerFeatureModule {
    private final VoiceRuntime runtime;
    private final VoiceEvidenceHost evidence;
    private final VoiceProcessingNotice notice;
    private final Runnable statusChanged;

    public VoiceFeatureModule(VoiceRuntime runtime, VoiceEvidenceHost evidence, VoiceProcessingNotice notice,
                              Runnable statusChanged) {
        this.runtime = runtime;
        this.evidence = evidence;
        this.notice = notice;
        this.statusChanged = statusChanged;
    }

    @Override
    public String name() {
        return "voice";
    }

    @Override
    public void start() {
        runtime.onStatusChange(this::integrationsChanged);
        evidence.start(statusChanged);
        runtime.start();
    }

    private void integrationsChanged() {
        evidence.voicePluginChanged();
        statusChanged.run();
    }

    @Override
    public void applyVoice(VoiceSettings settings) {
        evidence.apply(settings);
        notice.setActive(settings.getProcessingActive());
    }

    @Override
    public void applyLive(LiveSettingsSummary settings) {
        evidence.applyLive(settings);
    }

    @Override
    public void applyWatchList(LiveWatchListEvent watchList) {
        evidence.applyWatchList(watchList);
    }

    @Override
    public void reapply() {
        runtime.refreshIntegrations();
    }

    @Override
    public void playerJoined(UUID player) {
        runtime.playerJoined(player);
        evidence.playerJoined(player);
    }

    @Override
    public void playerLeft(UUID player) {
        evidence.playerLeft(player);
        runtime.playerLeft(player);
        notice.playerLeft(player);
    }

    @Override
    public void describe(FeatureStatusReport report) {
        report.voice(evidence.describe(runtime.status()));
    }

    @Override
    public void stop() {
        runtime.onStatusChange(null);
        runtime.stop();
        evidence.stop();
    }

    public void rankStaffTargetsBy(Predicate<UUID> targeted) {
        evidence.rankStaffTargetsBy(targeted);
    }

    public void staffTargetChanged(UUID player) {
        evidence.staffTargetChanged(player);
    }

    public VoiceRuntime runtime() {
        return runtime;
    }
}
