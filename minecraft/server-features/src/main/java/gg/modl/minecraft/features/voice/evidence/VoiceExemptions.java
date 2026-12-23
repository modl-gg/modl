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
import java.util.Collections;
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
    static final long UNPLACED_RETRY_SECONDS = 5L;

    private final FeatureScheduler scheduler;
    private final FeaturePlayerProvider players;
    private final Predicate<UUID> holdsPermission;
    private final Supplier<@Nullable VoiceApi> backend;
    private final ExemptionTarget target;
    private final PluginLogger logger;
    private final Set<UUID> unplaced = ConcurrentHashMap.newKeySet();
    private volatile @Nullable FeatureTask poll;
    private volatile @Nullable FeatureTask retry;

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
        retry = scheduler.runTimerAsync(this::retryUnplaced, UNPLACED_RETRY_SECONDS, UNPLACED_RETRY_SECONDS, TimeUnit.SECONDS);
        scheduler.runOnMainThread(this::checkOnline);
    }

    public void stop() {
        FeatureTask running = poll;
        poll = null;
        if (running != null) scheduler.cancelTask(running);
        FeatureTask retrying = retry;
        retry = null;
        if (retrying != null) scheduler.cancelTask(retrying);
        unplaced.clear();
    }

    public void playerJoined(UUID player) {
        scheduler.runOnMainThread(() -> check(Collections.singletonList(player)));
    }

    private void checkOnline() {
        check(online());
    }

    private void retryUnplaced() {
        if (unplaced.isEmpty()) return;
        scheduler.runOnMainThread(() -> {
            List<UUID> waiting = new ArrayList<>(online());
            waiting.retainAll(unplaced);
            unplaced.retainAll(waiting);
            check(waiting);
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
                    }
                    return;
                }
                for (UUID player : batch) settle(player, byPermission.contains(player), status);
            }, logger);
        }
    }

    private void settle(UUID player, boolean exemptByPermission, VoiceExemptionStatus status) {
        if (exemptByPermission || status.isExempt(player)) {
            unplaced.remove(player);
            target.exempt(player, true);
        } else if (status.answered(player)) {
            unplaced.remove(player);
            target.exempt(player, false);
        } else {
            unplaced.add(player);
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
