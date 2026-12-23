package gg.modl.backend.network;

import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

final class PlayerPlacementIndex {
    private final Clock clock;
    private final Map<String, Source> bySource = new LinkedHashMap<>();

    PlayerPlacementIndex(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean apply(NetworkSession core, HostedPlayersEvent event) {
        Source source = bySource.get(core.instanceId());
        if (source == null || !source.core.equals(core.coreIdentity())) {
            source = new Source(core.coreIdentity());
            bySource.put(core.instanceId(), source);
        }
        source.connectionId = core.connectionId();
        source.retireAt = null;
        return source.apply(event);
    }

    synchronized boolean isComplete(String sourceInstanceId) {
        Source source = bySource.get(sourceInstanceId);
        return source != null && source.complete;
    }

    synchronized boolean hasSources() {
        return !bySource.isEmpty();
    }

    synchronized Map<String, Map<String, Long>> byServer(Map<String, Long> muted) {
        Map<String, Map<String, Long>> byServer = new HashMap<>();
        for (Source source : bySource.values()) {
            muted.forEach((player, until) -> {
                String server = source.serverOf(player);
                if (server != null) {
                    byServer.computeIfAbsent(server, ignored -> new TreeMap<>()).put(player, until);
                }
            });
        }
        return byServer;
    }

    synchronized void coreClosed(String coreConnectionId) {
        Instant retireAt = clock.instant().plus(NetworkLimits.RETIRE_AFTER);
        for (Source source : bySource.values()) {
            if (coreConnectionId.equals(source.connectionId) && source.retireAt == null) {
                source.retireAt = retireAt;
            }
        }
    }

    synchronized boolean coreJoined(NetworkSession core) {
        Source returning = bySource.get(core.instanceId());
        if (returning != null && returning.core.equals(core.coreIdentity())) {
            returning.connectionId = core.connectionId();
            returning.retireAt = null;
            returning.awaitSnapshot();
        }
        boolean removed = false;
        for (Iterator<Map.Entry<String, Source>> iterator = bySource.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<String, Source> entry = iterator.next();
            Source source = entry.getValue();
            if (!entry.getKey().equals(core.instanceId()) && source.retireAt != null && source.core.equals(core.coreIdentity())) {
                iterator.remove();
                removed |= source.placesAnyone();
            }
        }
        return removed;
    }

    synchronized boolean retireDue() {
        Instant now = clock.instant();
        boolean removed = false;
        for (Iterator<Source> iterator = bySource.values().iterator(); iterator.hasNext(); ) {
            Source source = iterator.next();
            if (source.retireAt != null && !source.retireAt.isAfter(now)) {
                iterator.remove();
                removed |= source.placesAnyone();
            }
        }
        return removed;
    }

    static String normalized(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    private static final class Source {
        private final CoreIdentity core;
        private @Nullable String connectionId;
        private @Nullable Instant retireAt;
        private Map<String, String> placed = new HashMap<>();
        private Map<String, String> lastComplete = new HashMap<>();
        private boolean complete;

        private Source(CoreIdentity core) {
            this.core = core;
        }

        private boolean apply(HostedPlayersEvent event) {
            Map<String, String> before = effective();
            if (event.getReplace()) {
                if (complete) {
                    lastComplete = placed;
                }
                placed = new HashMap<>();
                complete = false;
            }
            for (String uuid : event.getLeftUuidsList()) {
                placed.remove(normalized(uuid));
                lastComplete.remove(normalized(uuid));
            }
            for (PlayerPlacement placement : event.getPlacementsList()) {
                String player = normalized(placement.getMinecraftUuid());
                if (!placed.containsKey(player) && placed.size() >= NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION) {
                    continue;
                }
                placed.put(player, normalized(placement.getServerName()));
            }
            if (event.getSnapshotComplete()) {
                complete = true;
                lastComplete = new HashMap<>();
            }
            return !Objects.equals(before, effective());
        }

        private void awaitSnapshot() {
            if (complete) {
                lastComplete = placed;
                placed = new HashMap<>();
            }
            complete = false;
        }

        private @Nullable String serverOf(String player) {
            String server = placed.get(player);
            return server != null || complete ? server : lastComplete.get(player);
        }

        private boolean placesAnyone() {
            return !placed.isEmpty() || !lastComplete.isEmpty();
        }

        private Map<String, String> effective() {
            if (complete) {
                return Map.copyOf(placed);
            }
            Map<String, String> effective = new HashMap<>(lastComplete);
            effective.putAll(placed);
            return effective;
        }
    }
}
