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
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class VoiceExemptions {
    public static final String PERMISSION = "modl.voice.exempt";
    static final long NOT_LISTENING = 0L;
    static final long CHECK_SECONDS = 1L;
    static final long EVERYONE_MILLIS = 60_000L;
    static final long FIRST_RETRY_MILLIS = 1_000L;
    static final long LAST_RETRY_MILLIS = 60_000L;

    private final FeatureScheduler scheduler;
    private final FeaturePlayerProvider players;
    private final Predicate<UUID> holdsPermission;
    private final Supplier<@Nullable VoiceApi> backend;
    private final ExemptionTarget target;
    private final LongSupplier listeningPeriod;
    private final LongSupplier monotonicMillis;
    private final PluginLogger logger;
    private volatile @Nullable ListeningPeriod period;
    private volatile @Nullable FeatureTask timer;

    public VoiceExemptions(FeatureScheduler scheduler, FeaturePlayerProvider players, Predicate<UUID> holdsPermission,
                           Supplier<@Nullable VoiceApi> backend, ExemptionTarget target, LongSupplier listeningPeriod,
                           LongSupplier monotonicMillis, PluginLogger logger) {
        this.scheduler = scheduler;
        this.players = players;
        this.holdsPermission = holdsPermission;
        this.backend = backend;
        this.target = target;
        this.listeningPeriod = listeningPeriod;
        this.monotonicMillis = monotonicMillis;
        this.logger = logger;
    }

    public void start() {
        stop();
        timer = scheduler.runTimerAsync(this::check, CHECK_SECONDS, CHECK_SECONDS, TimeUnit.SECONDS);
    }

    public void stop() {
        FeatureTask running = timer;
        timer = null;
        if (running != null) scheduler.cancelTask(running);
        period = null;
    }

    public void playerJoined(UUID player) {
        ListeningPeriod current = period;
        if (current != null) current.waiting.put(player, new Retry(monotonicMillis.getAsLong(), FIRST_RETRY_MILLIS));
    }

    private void check() {
        long number = listeningPeriod.getAsLong();
        if (number == NOT_LISTENING) {
            period = null;
            return;
        }
        ListeningPeriod current = period;
        if (current == null || current.number != number) {
            current = new ListeningPeriod(number);
            period = current;
        }
        long now = monotonicMillis.getAsLong();
        ListeningPeriod checked = current;
        if (checked.everyoneDue(now)) {
            scheduler.runOnMainThread(() -> ask(checked, online()));
            return;
        }
        Set<UUID> due = checked.due(now);
        if (due.isEmpty()) return;
        scheduler.runOnMainThread(() -> {
            List<UUID> online = online();
            online.retainAll(due);
            due.removeAll(online);
            checked.waiting.keySet().removeAll(due);
            ask(checked, online);
        });
    }

    private List<UUID> online() {
        List<UUID> online = new ArrayList<>();
        for (FeaturePlayer player : players.getOnlinePlayers()) online.add(player.getUniqueId());
        return online;
    }

    private void ask(ListeningPeriod asking, List<UUID> online) {
        List<Asked> undecided = new ArrayList<>();
        for (UUID player : online) {
            Retry retried = asking.waiting.remove(player);
            if (holdsPermission.test(player)) target.exempt(player, true);
            else undecided.add(new Asked(player, retried == null ? FIRST_RETRY_MILLIS : retried.nextDelayMillis));
        }
        for (int from = 0; from < undecided.size(); from += VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS) {
            List<Asked> batch = new ArrayList<>(undecided.subList(from,
                    Math.min(undecided.size(), from + VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS)));
            Futures.whenComplete(query(batch), (status, failure) -> settle(asking, batch, status, failure), logger);
        }
    }

    private void settle(ListeningPeriod asking, List<Asked> batch, @Nullable VoiceExemptionStatus status, @Nullable Throwable failure) {
        if (asking.number != listeningPeriod.getAsLong()) return;
        VoiceExemptionStatus answer = failure == null ? status : null;
        if (answer == null) {
            logger.debug("[voice] Could not read the voice exemptions: " + (failure == null ? "no answer" : failure.getMessage()));
        }
        long now = monotonicMillis.getAsLong();
        for (Asked asked : batch) {
            if (answer != null && answer.isExempt(asked.player)) target.exempt(asked.player, true);
            else if (answer != null && answer.answered(asked.player)) target.exempt(asked.player, false);
            else asking.waiting.putIfAbsent(asked.player, asked.retryAfter(now));
        }
    }

    private CompletableFuture<VoiceExemptionStatus> query(List<Asked> batch) {
        List<UUID> asked = new ArrayList<>(batch.size());
        for (Asked player : batch) asked.add(player.player);
        try {
            VoiceApi api = backend.get();
            if (api != null) return api.voiceExemptions(asked);
        } catch (RuntimeException notConnected) {
            return failed(notConnected);
        }
        return failed(new IllegalStateException("modl is not connected to the panel"));
    }

    private static CompletableFuture<VoiceExemptionStatus> failed(RuntimeException reason) {
        CompletableFuture<VoiceExemptionStatus> failed = new CompletableFuture<>();
        failed.completeExceptionally(reason);
        return failed;
    }

    public interface ExemptionTarget {
        void exempt(UUID player, boolean exempt);
    }

    private static final class ListeningPeriod {
        private final long number;
        private final Map<UUID, Retry> waiting = new ConcurrentHashMap<>();
        private @Nullable Long everyoneCheckedAt;

        private ListeningPeriod(long number) {
            this.number = number;
        }

        private synchronized boolean everyoneDue(long now) {
            Long checkedAt = everyoneCheckedAt;
            if (checkedAt != null && now - checkedAt < EVERYONE_MILLIS) return false;
            everyoneCheckedAt = now;
            return true;
        }

        private Set<UUID> due(long now) {
            Set<UUID> due = new HashSet<>();
            waiting.forEach((player, retry) -> {
                if (now - retry.dueAt >= 0) due.add(player);
            });
            return due;
        }
    }

    @Value
    private static class Retry {
        long dueAt;
        long nextDelayMillis;
    }

    @Value
    private static class Asked {
        UUID player;
        long retryDelayMillis;

        private Retry retryAfter(long now) {
            return new Retry(now + retryDelayMillis, Math.min(LAST_RETRY_MILLIS, retryDelayMillis * 2));
        }
    }
}
