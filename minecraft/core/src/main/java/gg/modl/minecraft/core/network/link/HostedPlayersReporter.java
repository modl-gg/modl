package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class HostedPlayersReporter {
    static final int CHUNK_SIZE = 1000;
    static final int PLACEMENT_CHUNK_SIZE = 256;
    static final long FLUSH_INTERVAL_MILLIS = 250;
    static final int EVENTS_PER_FLUSH = 2;
    static final long SNAPSHOT_MILLIS = 5 * 60_000L;

    private final Supplier<Map<UUID, String>> hostedPlayers;
    private final Predicate<RealtimeEnvelope> sender;
    private final PluginLogger logger;
    private final LongSupplier clock;
    private final PlacementObserver observer;
    private final Deque<HostedPlayersEvent.Builder> queued = new ArrayDeque<>();
    private Map<UUID, String> reported = new HashMap<>();
    private boolean connected;
    private boolean snapshotNeeded;
    private long snapshotQueuedAt;
    private long sequence;

    HostedPlayersReporter(Supplier<Map<UUID, String>> hostedPlayers, Predicate<RealtimeEnvelope> sender,
                          PluginLogger logger, LongSupplier clock) {
        this(hostedPlayers, sender, logger, clock, PlacementObserver.NONE);
    }

    HostedPlayersReporter(Supplier<Map<UUID, String>> hostedPlayers, Predicate<RealtimeEnvelope> sender,
                          PluginLogger logger, LongSupplier clock, PlacementObserver observer) {
        this.hostedPlayers = hostedPlayers;
        this.sender = sender;
        this.logger = logger;
        this.clock = clock;
        this.observer = observer;
    }

    void connected() {
        reportSafely(this::reportEverything);
    }

    void flush() {
        reportSafely(this::reportChanges);
    }

    synchronized void disconnected() {
        connected = false;
        queued.clear();
    }

    synchronized void resend() {
        snapshotNeeded = true;
    }

    private void reportSafely(Runnable report) {
        try {
            report.run();
        } catch (RuntimeException failure) {
            logger.debug("[network] Could not report the players on this server: " + failure);
        }
    }

    private synchronized void reportEverything() {
        connected = true;
        snapshot();
        drain();
    }

    private synchronized void reportChanges() {
        if (!connected) return;
        if (snapshotNeeded || clock.getAsLong() - snapshotQueuedAt >= SNAPSHOT_MILLIS) {
            snapshot();
        } else {
            queueChanges();
        }
        drain();
    }

    private void snapshot() {
        snapshotNeeded = false;
        snapshotQueuedAt = clock.getAsLong();
        queued.clear();
        Map<UUID, String> current = new HashMap<>(hostedPlayers.get());
        List<List<String>> joined = chunks(names(current.keySet()), CHUNK_SIZE);
        if (joined.isEmpty()) joined.add(new ArrayList<String>());
        boolean first = true;
        for (List<String> chunk : joined) {
            queued.add(event(current.size()).setReplace(first).addAllJoinedUuids(chunk));
            first = false;
        }
        queuePlacementChunks(placements(current), current.size());
        queued.getLast().setSnapshotComplete(true);
        reported = current;
        observer.replaced(current, snapshotQueuedAt);
    }

    private void queueChanges() {
        Map<UUID, String> current = new HashMap<>(hostedPlayers.get());
        if (current.equals(reported)) return;
        List<String> joined = new ArrayList<>();
        List<String> left = new ArrayList<>();
        List<UUID> departed = new ArrayList<>();
        List<String> unplaced = new ArrayList<>();
        Map<UUID, String> moved = new HashMap<>();
        for (Map.Entry<UUID, String> player : current.entrySet()) {
            String before = reported.get(player.getKey());
            if (before == null) joined.add(player.getKey().toString());
            if (!player.getValue().equals(before)) moved.put(player.getKey(), player.getValue());
            if (losesPlacement(before, player.getValue())) unplaced.add(player.getKey().toString());
        }
        for (UUID uuid : reported.keySet()) {
            if (current.containsKey(uuid)) continue;
            left.add(uuid.toString());
            departed.add(uuid);
        }
        List<List<String>> joinedChunks = chunks(joined, CHUNK_SIZE);
        List<List<String>> leftChunks = chunks(left, CHUNK_SIZE);
        int rounds = Math.max(joinedChunks.size(), leftChunks.size());
        for (int index = 0; index < rounds; index++) {
            HostedPlayersEvent.Builder event = event(current.size()).setReplace(false);
            if (index < joinedChunks.size()) event.addAllJoinedUuids(joinedChunks.get(index));
            if (index < leftChunks.size()) event.addAllLeftUuids(leftChunks.get(index));
            queued.add(event);
        }
        for (List<String> chunk : chunks(unplaced, CHUNK_SIZE)) {
            queued.add(event(current.size()).setReplace(false).addAllLeftUuids(chunk).addAllJoinedUuids(chunk));
        }
        queuePlacementChunks(placements(moved), current.size());
        reported = current;
        observer.changed(moved, departed, clock.getAsLong());
    }

    private void queuePlacementChunks(List<PlayerPlacement> placements, int onlineCount) {
        for (int start = 0; start < placements.size(); start += PLACEMENT_CHUNK_SIZE) {
            queued.add(event(onlineCount).setReplace(false)
                    .addAllPlacements(placements.subList(start, Math.min(placements.size(), start + PLACEMENT_CHUNK_SIZE))));
        }
    }

    private void drain() {
        for (int sent = 0; sent < EVENTS_PER_FLUSH; sent++) {
            HostedPlayersEvent.Builder next = queued.poll();
            if (next == null) return;
            HostedPlayersEvent event = next.setSequence(++sequence).build();
            if (!sender.test(RealtimeEnvelope.newBuilder().setHostedPlayers(event).build())) {
                queued.clear();
                snapshotNeeded = true;
                return;
            }
        }
    }

    private static boolean losesPlacement(@Nullable String before, String now) {
        return before != null && ServerNames.isKeyName(before) && !ServerNames.isKeyName(now);
    }

    private static HostedPlayersEvent.Builder event(int onlineCount) {
        return HostedPlayersEvent.newBuilder().setOnlineCount(onlineCount);
    }

    private static List<PlayerPlacement> placements(Map<UUID, String> players) {
        List<PlayerPlacement> placements = new ArrayList<>();
        for (Map.Entry<UUID, String> player : players.entrySet()) {
            if (!ServerNames.isKeyName(player.getValue())) continue;
            placements.add(PlayerPlacement.newBuilder()
                    .setMinecraftUuid(player.getKey().toString())
                    .setServerName(player.getValue())
                    .build());
        }
        return placements;
    }

    private static List<String> names(Iterable<UUID> uuids) {
        List<String> names = new ArrayList<>();
        for (UUID uuid : uuids) names.add(uuid.toString());
        return names;
    }

    private static List<List<String>> chunks(List<String> values, int size) {
        List<List<String>> chunks = new ArrayList<>();
        for (int start = 0; start < values.size(); start += size) {
            chunks.add(new ArrayList<>(values.subList(start, Math.min(values.size(), start + size))));
        }
        return chunks;
    }
}
