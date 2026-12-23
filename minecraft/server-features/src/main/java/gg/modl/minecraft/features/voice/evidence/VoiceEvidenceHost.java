package gg.modl.minecraft.features.voice.evidence;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.DetectedVoicePlugin;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.minecraft.core.voice.VoiceRuntime;
import gg.modl.minecraft.core.voice.VoiceStatus;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.proto.modl.v1.VoiceSettings;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class VoiceEvidenceHost {
    static final long RANK_PERIOD_SECONDS = 1L;

    private final VoiceRuntime runtime;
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
    private volatile @Nullable Running running;
    private volatile Supplier<Set<UUID>> staffTargets = Collections::emptySet;

    @Builder
    private VoiceEvidenceHost(VoiceRuntime runtime, FeatureScheduler scheduler, FeaturePlayerProvider players, EvidenceShare share,
                              LocalMediaFiles files, VoiceClipSender sender, Supplier<String> serverName, String minecraftVersion,
                              Predicate<UUID> exemptByPermission, Supplier<@Nullable VoiceApi> backend, PluginLogger logger,
                              SwitchableVoiceService service) {
        this.runtime = runtime;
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

    public void rankStaffTargetsFrom(Supplier<Set<UUID>> targets) {
        staffTargets = targets;
    }

    public synchronized void start(Runnable statusChanged) {
        if (running != null) return;
        VoiceEvidence evidence = VoiceEvidence.builder()
                .notice(runtime.processingNotice())
                .names(this::nameOf)
                .share(share)
                .files(files)
                .sender(sender)
                .serverName(serverName)
                .minecraftVersion(minecraftVersion)
                .voicePlugin(this::capturingPlugin)
                .decryptor(runtime::packetDecryptor)
                .logger(logger)
                .clock(System::currentTimeMillis)
                .build();
        VoiceExemptions exemptions = new VoiceExemptions(scheduler, players, exemptByPermission, backend, evidence, logger);
        evidence.open();
        FeatureTask sweep = scheduler.runTimerAsync(evidence::sweepFiles, LocalMediaFiles.SWEEP_DELAY_SECONDS,
                LocalMediaFiles.SWEEP_PERIOD_SECONDS, TimeUnit.SECONDS);
        Running started = new Running(evidence, exemptions, sweep, statusChanged);
        started.ranks = scheduler.runTimerAsync(() -> tick(started), RANK_PERIOD_SECONDS, RANK_PERIOD_SECONDS, TimeUnit.SECONDS);
        running = started;
        runtime.useEvidence(evidence);
        service.use(evidence);
        exemptions.start();
    }

    public synchronized void stop() {
        Running stopping = running;
        running = null;
        if (stopping == null) return;
        service.use(null);
        runtime.useEvidence(null);
        stopping.exemptions.stop();
        scheduler.cancelTask(stopping.sweep);
        FeatureTask ranks = stopping.ranks;
        if (ranks != null) scheduler.cancelTask(ranks);
        stopping.evidence.close();
    }

    public void apply(VoiceSettings settings) {
        Running current = running;
        if (current != null) current.evidence.apply(settings);
    }

    public void raiseBuffering(UUID player, VoiceBufferRank rank) {
        Running current = running;
        if (current != null) current.evidence.raiseBuffering(player, rank);
    }

    public void playerJoined(UUID player) {
        Running current = running;
        if (current != null) current.exemptions.playerJoined(player);
    }

    public void playerLeft(UUID player) {
        Running current = running;
        if (current != null) current.evidence.playerLeft(player);
    }

    public VoiceStatus describe(VoiceStatus status) {
        Running current = running;
        return current == null ? status
                : status.withEvidence(current.evidence.active(), current.evidence.memoryShareMb(), current.shed);
    }

    public @Nullable VoiceEvidence evidence() {
        Running current = running;
        return current == null ? null : current.evidence;
    }

    private @Nullable String nameOf(UUID player) {
        for (FeaturePlayer online : players.getOnlinePlayers()) {
            if (online.getUniqueId().equals(player)) return online.getName();
        }
        return null;
    }

    private void tick(Running current) {
        try {
            current.evidence.rankStaffTargets(staffTargets.get());
            boolean shed = current.evidence.bufferShed();
            if (shed == current.shed) return;
            current.shed = shed;
            current.statusChanged.run();
        } catch (RuntimeException failure) {
            logger.debug("[voice] Could not rank the voice buffers: " + failure);
        }
    }

    private @Nullable VoicePlugin capturingPlugin() {
        DetectedVoicePlugin capturing = runtime.status().getCapturing();
        return capturing == null ? null : capturing.toProto();
    }

    private static final class Running {
        private final VoiceEvidence evidence;
        private final VoiceExemptions exemptions;
        private final FeatureTask sweep;
        private final Runnable statusChanged;
        private volatile @Nullable FeatureTask ranks;
        private volatile boolean shed;

        private Running(VoiceEvidence evidence, VoiceExemptions exemptions, FeatureTask sweep, Runnable statusChanged) {
            this.evidence = evidence;
            this.exemptions = exemptions;
            this.sweep = sweep;
            this.statusChanged = statusChanged;
        }
    }
}
