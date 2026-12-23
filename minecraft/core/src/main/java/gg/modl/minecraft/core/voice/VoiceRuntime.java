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
    static final long EXEMPTION_REFRESH_SECONDS = 60L;
    static final long STATUS_CHECK_SECONDS = 5L;
    private static final String THREAD_NAME = "modl-voice";

    private final VoiceMuteRoster roster;
    private final VoicePlayers players;
    private final PluginLogger logger;
    private final VoiceIntegrationRegistry registry;
    private final MutedSpeakerNotices mutedSpeakers;
    private final VoiceProcessingNotice processing;
    private final VoiceExemptions exemptions;
    private final Set<UUID> online = ConcurrentHashMap.newKeySet();
    private volatile VoiceEvidenceTap evidence = VoiceEvidenceTap.NONE;
    private volatile Runnable statusChanged = VoiceRuntime::nobodyListens;
    private volatile VoiceStatus reportedStatus = VoiceStatus.NONE;
    private @Nullable ScheduledExecutorService scheduler;

    @Builder
    private VoiceRuntime(List<VoiceIntegration> integrations, VoiceMuteRoster roster, VoicePlayers players,
                         VoiceTexts texts, PluginLogger logger) {
        this.roster = roster;
        this.players = players;
        this.logger = logger;
        this.registry = new VoiceIntegrationRegistry(integrations, logger);
        this.mutedSpeakers = new MutedSpeakerNotices(roster, players, texts, System::currentTimeMillis);
        this.processing = new VoiceProcessingNotice(players, texts);
        this.exemptions = new VoiceExemptions(players);
    }

    public synchronized void start() {
        if (scheduler != null) return;
        ScheduledExecutorService started = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
        scheduler = started;
        Scheduling.withFixedDelay(started, this::refreshExemptions, EXEMPTION_REFRESH_SECONDS, EXEMPTION_REFRESH_SECONDS,
                TimeUnit.SECONDS, logger);
        Scheduling.withFixedDelay(started, this::checkIntegrations, STATUS_CHECK_SECONDS, STATUS_CHECK_SECONDS,
                TimeUnit.SECONDS, logger);
        registry.enable(this);
        reportStatus();
    }

    public synchronized void stop() {
        ScheduledExecutorService running = scheduler;
        scheduler = null;
        registry.disable();
        if (running != null) running.shutdownNow();
    }

    public void refreshIntegrations() {
        if (registry.refresh()) reportStatus();
    }

    public VoiceStatus status() {
        return registry.status();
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

    public void playerJoined(UUID player) {
        online.add(player);
        exemptions.refresh(player);
    }

    public void playerLeft(UUID player) {
        online.remove(player);
        mutedSpeakers.forget(player);
        processing.playerLeft(player);
        exemptions.playerLeft(player);
    }

    public VoiceProcessingNotice processingNotice() {
        return processing;
    }

    public VoiceExemptions exemptions() {
        return exemptions;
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
        if (registry.retryPending() || !registry.status().equals(reportedStatus)) reportStatus();
    }

    private void reportStatus() {
        reportedStatus = registry.status();
        statusChanged.run();
    }

    private void refreshExemptions() {
        for (UUID player : online) exemptions.refresh(player);
    }

    private static void nobodyListens() {
    }
}
