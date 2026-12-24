package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.api.http.response.VoiceExemptionStatus;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.voice.format.VoiceCaptureLimits;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class VoiceExemptions {
    public static final String PERMISSION = "modl.voice.exempt";
    static final long POLL_SECONDS = 60L;
    static final long PENDING_CHECK_SECONDS = 5L;

    private final FeatureScheduler scheduler;
    private final FeaturePlayerProvider players;
    private final Predicate<UUID> holdsPermission;
    private final Supplier<@Nullable VoiceApi> backend;
    private final ExemptionTarget target;
    private final PluginLogger logger;
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private volatile @Nullable FeatureTask poll;
    private volatile @Nullable FeatureTask pendingCheck;

    public VoiceExemptions(FeatureScheduler scheduler, FeaturePlayerProvider players, Predicate<UUID> holdsPermission,
                           Supplier<@Nullable VoiceApi> backend, ExemptionTarget target, PluginLogger logger) {
        this.scheduler = scheduler;
        this.players = players;
        this.holdsPermission = holdsPermission;
        this.backend = backend;
        this.target = target;
        this.logger = logger;
    }

    public void start() {
        stop();
        poll = scheduler.runTimerAsync(() -> scheduler.runOnMainThread(this::checkOnline), POLL_SECONDS, POLL_SECONDS,
                TimeUnit.SECONDS);
        pendingCheck = scheduler.runTimerAsync(this::checkPending, PENDING_CHECK_SECONDS, PENDING_CHECK_SECONDS, TimeUnit.SECONDS);
        scheduler.runOnMainThread(this::checkOnline);
    }

    public void stop() {
        FeatureTask running = poll;
        poll = null;
        if (running != null) scheduler.cancelTask(running);
        FeatureTask checking = pendingCheck;
        pendingCheck = null;
        if (checking != null) scheduler.cancelTask(checking);
        pending.clear();
    }

    public void playerJoined(UUID player) {
        pending.add(player);
    }

    private void checkOnline() {
        check(online());
    }

    void checkPending() {
        if (pending.isEmpty()) return;
        scheduler.runOnMainThread(() -> {
            Set<UUID> waiting = new HashSet<>(pending);
            pending.removeAll(waiting);
            List<UUID> online = online();
            online.retainAll(waiting);
            check(online);
        });
    }

    private List<UUID> online() {
        List<UUID> online = new ArrayList<>();
        for (FeaturePlayer player : players.getOnlinePlayers()) online.add(player.getUniqueId());
        return online;
    }

    void check(List<UUID> online) {
        if (online.isEmpty()) return;
        Set<UUID> byPermission = new HashSet<>();
        for (UUID player : online) {
            if (holdsPermission.test(player)) byPermission.add(player);
        }
        for (int from = 0; from < online.size(); from += VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS) {
            List<UUID> batch = new ArrayList<>(online.subList(from, Math.min(online.size(), from + VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS)));
            Futures.whenComplete(query(batch), (status, failure) -> {
                if (failure != null || status == null) {
                    logger.debug("[voice] Could not read the voice exemptions: "
                            + (failure == null ? "no answer" : failure.getMessage()));
                    for (UUID player : batch) {
                        if (byPermission.contains(player)) target.exempt(player, true);
                        else pending.add(player);
                    }
                    return;
                }
                for (UUID player : batch) settle(player, byPermission.contains(player), status);
            }, logger);
        }
    }

    private void settle(UUID player, boolean exemptByPermission, VoiceExemptionStatus status) {
        if (exemptByPermission || status.isExempt(player)) {
            target.exempt(player, true);
        } else if (status.answered(player)) {
            target.exempt(player, false);
        } else {
            pending.add(player);
        }
    }

    private CompletableFuture<VoiceExemptionStatus> query(List<UUID> batch) {
        try {
            VoiceApi api = backend.get();
            if (api != null) return api.voiceExemptions(batch);
        } catch (RuntimeException notConnected) {
            CompletableFuture<VoiceExemptionStatus> failed = new CompletableFuture<>();
            failed.completeExceptionally(notConnected);
            return failed;
        }
        CompletableFuture<VoiceExemptionStatus> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("modl is not connected to the panel"));
        return failed;
    }

    public interface ExemptionTarget {
        void exempt(UUID player, boolean exempt);
    }
}
