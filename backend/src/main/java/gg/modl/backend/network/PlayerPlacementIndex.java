package gg.modl.backend.network;

import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class PlayerPlacementIndex {
    private final Map<String, Map<String, String>> byCore = new HashMap<>();

    synchronized boolean apply(String coreConnectionId, HostedPlayersEvent event) {
        Map<String, String> placed = byCore.computeIfAbsent(coreConnectionId, ignored -> new HashMap<>());
        Map<String, String> before = new HashMap<>(placed);
        if (event.getReplace()) {
            placed.clear();
        }
        event.getLeftUuidsList().forEach(uuid -> placed.remove(normalized(uuid)));
        for (PlayerPlacement placement : event.getPlacementsList()) {
            String player = normalized(placement.getMinecraftUuid());
            if (!placed.containsKey(player) && placed.size() >= NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION) {
                continue;
            }
            placed.put(player, normalized(placement.getServerName()));
        }
        return !Objects.equals(before, placed);
    }

    synchronized Set<String> playersOn(String serverName) {
        String wanted = normalized(serverName);
        Set<String> players = new HashSet<>();
        for (Map<String, String> placed : byCore.values()) {
            placed.forEach((player, server) -> {
                if (server.equals(wanted)) {
                    players.add(player);
                }
            });
        }
        return players;
    }

    synchronized boolean forget(String coreConnectionId) {
        Map<String, String> removed = byCore.remove(coreConnectionId);
        return removed != null && !removed.isEmpty();
    }

    private static String normalized(String text) {
        return text.toLowerCase(Locale.ROOT);
    }
}
