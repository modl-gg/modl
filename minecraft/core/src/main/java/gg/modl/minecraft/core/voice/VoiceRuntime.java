package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.proto.modl.v1.VoiceSettings;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class VoiceRuntime implements VoiceHost {
    static final long STATUS_CHECK_SECONDS = 5L;
    private static final String THREAD_NAME = "modl-voice";

    private final VoiceMuteRoster roster;
    private final VoicePlayers players;
    private final PluginLogger logger;
    private final VoiceIntegrationRegistry registry;
    private final MutedSpeakerNotices mutedSpeakers;
    private final VoiceProcessingNotice processing;
    private final Set<UUID> online = ConcurrentHashMap.newKeySet();
    private volatile VoiceEvidenceTap evidence = VoiceEvidenceTap.NONE;
    private volatile @Nullable VoicePacketDecryptor decryptor;
    private volatile Runnable statusChanged = VoiceRuntime::nobodyListens;
    private volatile VoiceStatus reportedStatus = VoiceStatus.NONE;
    private boolean started;
    private @Nullable ScheduledExecutorService watcher;

    @Builder
    private VoiceRuntime(List<VoiceIntegration> integrations, VoiceMuteRoster roster, VoicePlayers players,
                         VoiceTexts texts, PluginLogger logger) {
        this.roster = roster;
        this.players = players;
        this.logger = logger;
        this.registry = new VoiceIntegrationRegistry(integrations, logger);
        this.mutedSpeakers = new MutedSpeakerNotices(roster, players, texts, System::currentTimeMillis);
        this.processing = new VoiceProcessingNotice(players, texts);
    }

    public synchronized void start() {
        if (started) return;
        started = true;
        registry.enable(this);
        watchIntegrations();
        reportStatus();
    }

    public synchronized void stop() {
        started = false;
        watchIntegrations();
        registry.disable();
    }

    public void refreshIntegrations() {
        boolean changed = registry.refresh();
        watchIntegrations();
        if (changed) reportStatus();
    }

    public VoiceStatus status() {
        return registry.status();
    }

    public VoiceStatus reportedStatus() {
        return reportedStatus;
    }

    public void onStatusChange(@Nullable Runnable listener) {
        statusChanged = listener == null ? VoiceRuntime::nobodyListens : listener;
    }

    public void applySettings(VoiceSettings settings) {
        processing.setActive(settings.getProcessingActive());
    }

    public void useEvidence(@Nullable VoiceEvidenceTap tap) {
        evidence = tap == null ? VoiceEvidenceTap.NONE : tap;
    }

    public @Nullable VoicePacketDecryptor packetDecryptor() {
        return decryptor;
    }

    @Override
    public void decryptPacketsWith(@Nullable VoicePacketDecryptor next) {
        decryptor = next;
    }

    public void playerJoined(UUID player) {
        online.add(player);
    }

    public void playerLeft(UUID player) {
        online.remove(player);
        mutedSpeakers.forget(player);
        processing.playerLeft(player);
    }

    public VoiceProcessingNotice processingNotice() {
        return processing;
    }

    @Override
    public VoiceMuteRoster roster() {
        return roster;
    }

    @Override
    public MutedSpeakerNotifier mutedSpeakers() {
        return mutedSpeakers;
    }

    @Override
    public VoiceEvidenceTap evidence() {
        return evidence;
    }

    @Override
    public VoiceSessions sessions() {
        return processing;
    }

    @Override
    public VoicePlayers players() {
        return players;
    }

    @Override
    public Collection<UUID> onlinePlayers() {
        return Collections.unmodifiableSet(online);
    }

    @Override
    public PluginLogger logger() {
        return logger;
    }

    private void checkIntegrations() {
        boolean retried = registry.retryPending();
        boolean announced = registry.announceReady();
        if (retried || announced || !registry.status().equals(reportedStatus)) reportStatus();
        watchIntegrations();
    }

    private synchronized void watchIntegrations() {
        boolean wanted = started && registry.needsWatching();
        ScheduledExecutorService running = watcher;
        if (wanted && running == null) {
            ScheduledExecutorService next = Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, THREAD_NAME);
                thread.setDaemon(true);
                return thread;
            });
            watcher = next;
            Scheduling.withFixedDelay(next, this::checkIntegrations, STATUS_CHECK_SECONDS, STATUS_CHECK_SECONDS,
                    TimeUnit.SECONDS, logger);
        } else if (!wanted && running != null) {
            watcher = null;
            running.shutdownNow();
        }
    }

    private void reportStatus() {
        reportedStatus = registry.status();
        statusChanged.run();
    }

    private static void nobodyListens() {
    }
}
