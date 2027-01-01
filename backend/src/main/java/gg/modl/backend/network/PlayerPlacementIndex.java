package gg.modl.backend.network;

import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

final class PlayerPlacementIndex {
    private final Clock clock;
    private final RetiringSources<Source> sources;
    private final Map<String, LastPlacement> recent = new LinkedHashMap<>();

    PlayerPlacementIndex(Clock clock) {
        this.clock = clock;
        this.sources = new RetiringSources<>(clock);
    }

    synchronized boolean apply(NetworkSession core, HostedPlayersEvent event, List<String> unplacedUuids) {
        Source source = sourceOf(core);
        Map<String, String> before = source.effective();
        source.apply(event, unplacedUuids);
        Map<String, String> after = source.effective();
        if (before.equals(after)) {
            return false;
        }
        rememberDepartures(before, after);
        return true;
    }

    synchronized boolean isSettled(String sourceInstanceId) {
        return sources.find(sourceInstanceId).filter(source -> source.settled(clock.instant())).isPresent();
    }

    synchronized boolean hasSources() {
        return !sources.isEmpty();
    }

    synchronized Map<String, Map<String, Long>> byServer(Map<String, Long> muted) {
        Map<String, Map<String, Long>> byServer = new HashMap<>();
        for (Source source : sources.all()) {
            muted.forEach((player, until) -> {
                String server = source.serverOf(player);
                if (server != null) {
                    byServer.computeIfAbsent(server, ignored -> new TreeMap<>()).put(player, until);
                }
            });
        }
        return byServer;
    }

    synchronized boolean isHostedByAnOpenCore(String player) {
        return sources.open().stream().anyMatch(source -> source.serverOf(player) != null);
    }

    synchronized Optional<String> serverOf(String playerUuid) {
        String player = normalized(playerUuid);
        for (Source source : sources.all()) {
            String server = source.serverOf(player);
            if (server != null) {
                return Optional.of(server);
            }
        }
        return Optional.empty();
    }

    synchronized boolean recentlyOn(String playerUuid, String serverName) {
        LastPlacement last = recent.get(normalized(playerUuid));
        return last != null && last.until().isAfter(clock.instant()) && last.server().equals(normalized(serverName));
    }

    synchronized void coreClosed(String coreConnectionId) {
        sources.closed(coreConnectionId);
    }

    synchronized boolean coreJoined(NetworkSession core) {
        List<Source> replaced = sources.joined(core.instanceId(), core.coreIdentity(), core.connectionId());
        sourceOf(core).awaitSnapshot();
        return placeAnyone(replaced);
    }

    synchronized boolean retireDue() {
        forgetExpiredPlacements();
        return placeAnyone(sources.due());
    }

    static String normalized(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    private Source sourceOf(NetworkSession core) {
        return sources.claim(core.instanceId(), core.coreIdentity(), core.connectionId(), () -> new Source(clock.instant()));
    }

    private void rememberDepartures(Map<String, String> before, Map<String, String> after) {
        Instant until = clock.instant().plus(NetworkLimits.PLACEMENT_MEMORY);
        before.forEach((player, server) -> {
            if (!server.equals(after.get(player))) {
                recent.remove(player);
                recent.put(player, new LastPlacement(server, until));
            }
        });
        Iterator<LastPlacement> oldest = recent.values().iterator();
        while (recent.size() > NetworkLimits.REMEMBERED_PLACEMENTS) {
            oldest.next();
            oldest.remove();
        }
    }

    private void forgetExpiredPlacements() {
        Instant now = clock.instant();
        recent.values().removeIf(last -> !last.until().isAfter(now));
    }

    private static boolean placeAnyone(List<Source> removed) {
        return removed.stream().anyMatch(Source::placesAnyone);
    }

    private record LastPlacement(String server, Instant until) {
    }

    private static final class Source {
        private final Instant firstSeenAt;
        private Map<String, String> placed = new HashMap<>();
        private Map<String, String> lastComplete = new HashMap<>();
        private boolean complete;
        private boolean everComplete;

        private Source(Instant firstSeenAt) {
            this.firstSeenAt = firstSeenAt;
        }

        private boolean settled(Instant now) {
            return everComplete || !firstSeenAt.plus(NetworkLimits.FIRST_PLACEMENT_SNAPSHOT_WAIT).isAfter(now);
        }

        private void apply(HostedPlayersEvent event, List<String> unplacedUuids) {
            if (event.getReplace()) {
                if (complete) {
                    lastComplete = placed;
                }
                placed = new HashMap<>();
                complete = false;
            }
            event.getLeftUuidsList().forEach(this::remove);
            unplacedUuids.forEach(this::remove);
            for (PlayerPlacement placement : event.getPlacementsList()) {
                String player = normalized(placement.getMinecraftUuid());
                if (!placed.containsKey(player) && placed.size() >= NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION) {
                    continue;
                }
                placed.put(player, normalized(placement.getServerName()));
            }
            if (event.getSnapshotComplete()) {
                complete = true;
                everComplete = true;
                lastComplete = new HashMap<>();
            }
        }

        private void remove(String uuid) {
            placed.remove(normalized(uuid));
            lastComplete.remove(normalized(uuid));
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
