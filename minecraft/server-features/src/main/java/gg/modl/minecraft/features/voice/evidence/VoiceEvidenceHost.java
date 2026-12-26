package gg.modl.minecraft.features.voice.evidence;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.DetectedVoicePlugin;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.minecraft.core.voice.VoiceProcessingNotice;
import gg.modl.minecraft.core.voice.VoiceRuntime;
import gg.modl.minecraft.core.voice.VoiceStatus;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.minecraft.features.voice.live.DisruptiveMicrophoneReports;
import gg.modl.minecraft.features.voice.live.LiveSegmentUploader;
import gg.modl.minecraft.features.voice.live.LiveVoice;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.recording.MicActivityMeter;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class VoiceEvidenceHost {
    static final long SHED_CHECK_SECONDS = 1L;

    private final VoiceRuntime runtime;
    private final VoiceProcessingNotice notice;
    private final FeatureScheduler scheduler;
    private final FeaturePlayerProvider players;
    private final EvidenceShare share;
    private final LocalMediaFiles files;
    private final VoiceClipSender sender;
    private final Supplier<String> serverName;
    private final String minecraftVersion;
    private final Predicate<UUID> exemptByPermission;
    private final Supplier<@Nullable VoiceApi> backend;
    private final PluginLogger logger;
    private final SwitchableVoiceService service;
    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    private final AtomicBoolean namesRefreshing = new AtomicBoolean();
    private volatile @Nullable Running running;
    private volatile Predicate<UUID> staffTargeted = player -> false;

    @Builder
    private VoiceEvidenceHost(VoiceRuntime runtime, VoiceProcessingNotice notice, FeatureScheduler scheduler,
                              FeaturePlayerProvider players, EvidenceShare share, LocalMediaFiles files, VoiceClipSender sender, Supplier<String> serverName, String minecraftVersion,
                              Predicate<UUID> exemptByPermission, Supplier<@Nullable VoiceApi> backend, PluginLogger logger,
                              SwitchableVoiceService service) {
        this.runtime = runtime;
        this.notice = notice;
        this.scheduler = scheduler;
        this.players = players;
        this.share = share;
        this.files = files;
        this.sender = sender;
        this.serverName = serverName;
        this.minecraftVersion = minecraftVersion;
        this.exemptByPermission = exemptByPermission;
        this.backend = backend;
        this.logger = logger;
        this.service = service;
    }

    public void rankStaffTargetsBy(Predicate<UUID> targeted) {
        staffTargeted = targeted;
    }

    public void staffTargetChanged(UUID player) {
        Running current = running;
        if (current != null) current.evidence.staffTargetChanged(player);
    }

    public synchronized void start(Runnable statusChanged) {
        if (running != null) return;
        MicActivityMeter meter = new MicActivityMeter();
        VoiceEvidence evidence = VoiceEvidence.builder()
                .notice(notice)
                .names(names::get)
                .staffTargeted(player -> staffTargeted.test(player))
                .share(share)
                .files(files)
                .sender(sender)
                .serverName(serverName)
                .minecraftVersion(minecraftVersion)
                .voicePlugin(this::capturingPlugin)
                .decryptor(runtime::packetDecryptor)
                .meter(meter)
                .logger(logger)
                .clock(System::currentTimeMillis)
                .build();
        VoiceExemptions exemptions = new VoiceExemptions(scheduler, players, exemptByPermission, backend, evidence,
                evidence::listeningPeriod, () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), logger);
        evidence.open();
        FeatureTask sweep = scheduler.runTimerAsync(evidence::sweepFiles, LocalMediaFiles.SWEEP_DELAY_SECONDS,
                LocalMediaFiles.SWEEP_PERIOD_SECONDS, TimeUnit.SECONDS);
        LiveVoice live = new LiveVoice(evidence, meter,
                new LiveSegmentUploader(backend, serverName, minecraftVersion, this::capturingPlugin, logger),
                new DisruptiveMicrophoneReports(backend, serverName, logger), System::currentTimeMillis);
        Running started = new Running(evidence, exemptions, live, sweep, statusChanged);
        started.shedCheck = scheduler.runTimerAsync(() -> checkShed(started), SHED_CHECK_SECONDS, SHED_CHECK_SECONDS, TimeUnit.SECONDS);
        started.liveTick = scheduler.runTimerAsync(() -> tickLive(live), LiveVoice.TICK_SECONDS, LiveVoice.TICK_SECONDS, TimeUnit.SECONDS);
        running = started;
        runtime.useEvidence(evidence);
        service.use(evidence);
        for (FeaturePlayer online : players.getOnlinePlayers()) adopt(evidence, online);
        exemptions.start();
    }

    private void adopt(VoiceEvidence evidence, FeaturePlayer online) {
        UUID player = online.getUniqueId();
        names.put(player, online.getName());
        evidence.playerOnline(player);
        if (!players.isOnline(player)) playerLeft(player);
    }

    public synchronized void stop() {
        Running stopping = running;
        running = null;
        if (stopping == null) return;
        service.use(null);
        runtime.useEvidence(null);
        stopping.exemptions.stop();
        scheduler.cancelTask(stopping.sweep);
        FeatureTask shedCheck = stopping.shedCheck;
        if (shedCheck != null) scheduler.cancelTask(shedCheck);
        FeatureTask liveTick = stopping.liveTick;
        if (liveTick != null) scheduler.cancelTask(liveTick);
        stopping.live.stop();
        stopping.evidence.close();
        names.clear();
    }

    public void apply(VoiceSettings settings) {
        Running current = running;
        if (current != null) current.evidence.apply(settings);
    }

    public void applyLive(LiveSettingsSummary settings) {
        Running current = running;
        if (current != null) current.live.apply(settings);
    }

    public void applyWatchList(LiveWatchListEvent watchList) {
        Running current = running;
        if (current != null) current.live.apply(watchList);
    }

    private void tickLive(LiveVoice live) {
        try {
            live.tick();
        } catch (RuntimeException failure) {
            logger.debug("[live] Could not send live voice: " + failure);
        }
    }

    public void voicePluginChanged() {
        Running current = running;
        if (current != null) current.evidence.voicePluginChanged();
    }

    public void playerJoined(UUID player) {
        Running current = running;
        if (current == null) return;
        current.evidence.playerJoined(player);
        if (namesRefreshing.compareAndSet(false, true)) scheduler.runOnMainThread(this::rememberOnlineNames);
        current.exemptions.playerJoined(player);
    }

    public void playerLeft(UUID player) {
        Running current = running;
        if (current != null) current.evidence.playerLeft(player);
        names.remove(player);
    }

    public VoiceStatus describe(VoiceStatus status) {
        Running current = running;
        return current == null ? status
                : status.withBuffers(current.evidence.active(), current.evidence.liveActive(), current.evidence.memoryShareMb(),
                        current.shed);
    }

    private void rememberOnlineNames() {
        namesRefreshing.set(false);
        Running current = running;
        if (current == null) return;
        for (FeaturePlayer online : players.getOnlinePlayers()) {
            UUID player = online.getUniqueId();
            if (names.containsKey(player) || !current.evidence.isPresent(player)) continue;
            names.put(player, online.getName());
            if (!current.evidence.isPresent(player)) names.remove(player);
        }
    }

    private void checkShed(Running current) {
        try {
            boolean shed = current.evidence.bufferShed();
            if (shed == current.shed) return;
            current.shed = shed;
            current.statusChanged.run();
        } catch (RuntimeException failure) {
            logger.debug("[voice] Could not check the voice buffers: " + failure);
        }
    }

    private @Nullable VoicePlugin capturingPlugin() {
        DetectedVoicePlugin capturing = runtime.reportedStatus().getCapturing();
        return capturing == null ? null : capturing.toProto();
    }

    private static final class Running {
        private final VoiceEvidence evidence;
        private final VoiceExemptions exemptions;
        private final LiveVoice live;
        private final FeatureTask sweep;
        private final Runnable statusChanged;
        private volatile @Nullable FeatureTask shedCheck;
        private volatile @Nullable FeatureTask liveTick;
        private volatile boolean shed;

        private Running(VoiceEvidence evidence, VoiceExemptions exemptions, LiveVoice live, FeatureTask sweep,
                        Runnable statusChanged) {
            this.evidence = evidence;
            this.exemptions = exemptions;
            this.live = live;
            this.sweep = sweep;
            this.statusChanged = statusChanged;
        }
    }
}
