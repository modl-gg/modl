package gg.modl.backend.network;

import gg.modl.proto.modl.v1.HostedPlayersEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class HostedPlayerIndex {
    private final Map<String, Hosted> byCore = new ConcurrentHashMap<>();

    void apply(String coreConnectionId, HostedPlayersEvent event) {
        byCore.computeIfAbsent(coreConnectionId, ignored -> new Hosted()).apply(event);
    }

    Optional<String> coreHosting(String playerUuid, List<String> candidateCores) {
        String wanted = normalized(playerUuid);
        List<String> hosting = new ArrayList<>();
        for (String core : candidateCores) {
            Hosted hosted = byCore.get(core);
            if (hosted != null && hosted.hosts(wanted)) {
                hosting.add(core);
            }
        }
        return hosting.size() == 1 ? Optional.of(hosting.get(0)) : Optional.empty();
    }

    void forget(String coreConnectionId) {
        byCore.remove(coreConnectionId);
    }

    private static String normalized(String uuid) {
        return uuid.toLowerCase(Locale.ROOT);
    }

    private static final class Hosted {
        private Set<String> current = new HashSet<>();
        private Set<String> lastComplete = new HashSet<>();
        private boolean complete;

        private synchronized void apply(HostedPlayersEvent event) {
            if (event.getReplace()) {
                if (complete) {
                    lastComplete = current;
                }
                current = new HashSet<>();
                complete = false;
            }
            for (String uuid : event.getLeftUuidsList()) {
                current.remove(normalized(uuid));
                lastComplete.remove(normalized(uuid));
            }
            for (String uuid : event.getJoinedUuidsList()) {
                if (current.size() >= NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION) {
                    break;
                }
                current.add(normalized(uuid));
            }
            if (event.getSnapshotComplete()) {
                complete = true;
                lastComplete = new HashSet<>();
            }
        }

        private synchronized boolean hosts(String player) {
            return current.contains(player) || lastComplete.contains(player);
        }
    }
}
