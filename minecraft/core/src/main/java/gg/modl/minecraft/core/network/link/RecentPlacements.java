package gg.modl.minecraft.core.network.link;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class RecentPlacements {
    static final long KEEP_MILLIS = 5L * 60_000L;
    static final long SAMPLE_MILLIS = 1_000L;
    static final int MAX_SERVERS_PER_PLAYER = 8;

    private final Map<UUID, Map<String, Seen>> placements = new HashMap<>();

    synchronized void observe(Map<UUID, String> online, long nowMs) {
        for (Map.Entry<UUID, String> player : online.entrySet()) {
            String server = player.getValue();
            if (server.isEmpty()) continue;
            Map<String, Seen> servers = placements.computeIfAbsent(player.getKey(), ignored -> new LinkedHashMap<>());
            String key = server.toLowerCase(Locale.ROOT);
            Seen seen = servers.remove(key);
            servers.put(key, seen == null ? new Seen(server, nowMs) : seen.at(nowMs));
            trimServers(servers);
        }
        forgetOlderThan(nowMs - KEEP_MILLIS);
    }

    synchronized List<String> serversSince(UUID player, long sinceMs) {
        Map<String, Seen> servers = placements.get(player);
        if (servers == null) return Collections.emptyList();
        List<String> recent = new ArrayList<>();
        for (Seen seen : servers.values()) {
            if (seen.lastSeenMs >= sinceMs) recent.add(seen.server);
        }
        Collections.reverse(recent);
        return Collections.unmodifiableList(recent);
    }

    private void forgetOlderThan(long cutoffMs) {
        Iterator<Map<String, Seen>> players = placements.values().iterator();
        while (players.hasNext()) {
            Map<String, Seen> servers = players.next();
            servers.values().removeIf(seen -> seen.lastSeenMs < cutoffMs);
            if (servers.isEmpty()) players.remove();
        }
    }

    private static void trimServers(Map<String, Seen> servers) {
        Iterator<String> oldest = servers.keySet().iterator();
        while (servers.size() > MAX_SERVERS_PER_PLAYER && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    private static final class Seen {
        private final String server;
        private final long lastSeenMs;

        private Seen(String server, long lastSeenMs) {
            this.server = server;
            this.lastSeenMs = lastSeenMs;
        }

        private Seen at(long nowMs) {
            return new Seen(server, nowMs);
        }
    }
}
