package gg.modl.minecraft.core.network.link;

import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

final class RecentPlacements implements PlacementObserver {
    static final int MAX_SERVERS_PER_PLAYER = 8;
    private static final long PRESENT = Long.MAX_VALUE;

    private final LongSupplier keepMillis;
    private final Map<UUID, Map<String, Visit>> visits = new HashMap<>();
    private final Deque<Departure> departures = new ArrayDeque<>();

    RecentPlacements(LongSupplier keepMillis) {
        this.keepMillis = keepMillis;
    }

    @Override
    public synchronized void changed(Map<UUID, String> moved, Collection<UUID> left, long nowMs) {
        for (Map.Entry<UUID, String> player : moved.entrySet()) place(player.getKey(), player.getValue(), nowMs);
        for (UUID player : left) depart(player, nowMs);
        expire(nowMs);
    }

    @Override
    public synchronized void replaced(Map<UUID, String> online, long nowMs) {
        for (UUID known : new ArrayList<>(visits.keySet())) {
            if (!online.containsKey(known)) depart(known, nowMs);
        }
        for (Map.Entry<UUID, String> player : online.entrySet()) place(player.getKey(), player.getValue(), nowMs);
        expire(nowMs);
    }

    synchronized List<String> recentServers(UUID player, long nowMs) {
        Map<String, Visit> servers = visits.get(player);
        if (servers == null) return Collections.emptyList();
        long since = nowMs - keepMillis.getAsLong();
        List<String> recent = new ArrayList<>();
        for (Visit visit : servers.values()) {
            if (visit.leftAtMs >= since) recent.add(visit.server);
        }
        Collections.reverse(recent);
        return Collections.unmodifiableList(recent);
    }

    private void place(UUID player, String server, long nowMs) {
        Map<String, Visit> servers = visits.get(player);
        String key = server.toLowerCase(Locale.ROOT);
        if (servers != null) {
            Visit current = present(servers);
            if (current != null && current.key.equals(key)) return;
            if (current != null) leave(player, current, nowMs);
        }
        if (server.isEmpty()) return;
        if (servers == null) {
            servers = new LinkedHashMap<>();
            visits.put(player, servers);
        }
        servers.remove(key);
        servers.put(key, new Visit(key, server));
        trim(servers);
    }

    private void depart(UUID player, long nowMs) {
        Map<String, Visit> servers = visits.get(player);
        if (servers == null) return;
        Visit current = present(servers);
        if (current != null) leave(player, current, nowMs);
    }

    private void leave(UUID player, Visit visit, long nowMs) {
        visit.leftAtMs = nowMs;
        departures.addLast(new Departure(player, nowMs));
    }

    private void expire(long nowMs) {
        long cutoff = nowMs - keepMillis.getAsLong();
        while (true) {
            Departure oldest = departures.peekFirst();
            if (oldest == null || oldest.atMs >= cutoff) return;
            departures.removeFirst();
            UUID player = oldest.player;
            Map<String, Visit> servers = visits.get(player);
            if (servers == null) continue;
            servers.values().removeIf(visit -> visit.leftAtMs < cutoff);
            if (servers.isEmpty()) visits.remove(player);
        }
    }

    private static @Nullable Visit present(Map<String, Visit> servers) {
        @Nullable Visit last = null;
        for (Visit visit : servers.values()) last = visit;
        return last != null && last.leftAtMs == PRESENT ? last : null;
    }

    private static void trim(Map<String, Visit> servers) {
        Iterator<Visit> oldest = servers.values().iterator();
        while (servers.size() > MAX_SERVERS_PER_PLAYER && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    private static final class Visit {
        private final String key;
        private final String server;
        private long leftAtMs = PRESENT;

        private Visit(String key, String server) {
            this.key = key;
            this.server = server;
        }
    }

    private static final class Departure {
        private final UUID player;
        private final long atMs;

        private Departure(UUID player, long atMs) {
            this.player = player;
            this.atMs = atMs;
        }
    }
}
