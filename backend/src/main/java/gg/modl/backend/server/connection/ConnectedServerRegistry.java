package gg.modl.backend.server.connection;

import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.network.NetworkLimits;
import gg.modl.proto.modl.v1.ServerRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ConnectedServerRegistry {
    static final Duration EXPIRY = Duration.ofMinutes(10);
    static final int CAPACITY = 2 * NetworkLimits.MAX_MEMBERS;

    private final Clock clock;
    private final LiveNetworkView liveNetwork;
    private final Map<String, ConnectedServer> servers = new LinkedHashMap<>();

    public synchronized void recordStartup(String instanceId, ServerStartupReport report) {
        Instant now = clock.instant();
        makeRoomFor(instanceId, now);
        ConnectedServer started = ConnectedServer.started(instanceId, report, now);
        ConnectedServer known = servers.get(instanceId);
        servers.put(instanceId, known == null ? started : started.continuing(known));
    }

    public synchronized void recordHeartbeat(ServerHeartbeat heartbeat) {
        if (heartbeat.instanceId().isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        ConnectedServer known = servers.get(heartbeat.instanceId());
        if (known != null) {
            servers.put(heartbeat.instanceId(), known.withHeartbeat(heartbeat, now));
            return;
        }
        makeRoomFor(heartbeat.instanceId(), now);
        servers.put(heartbeat.instanceId(), ConnectedServer.firstHeartbeat(heartbeat, now));
    }

    public synchronized List<ConnectedServer> reported() {
        removeExpired(clock.instant(), liveInstanceIds());
        return List.copyOf(servers.values());
    }

    public boolean isLive(String instanceId, @Nullable String keyName, ServerRole role) {
        return liveNetwork.sessions().stream().anyMatch(session -> session.instanceId().equals(instanceId)
            && Objects.equals(session.keyName(), keyName) && session.role() == role);
    }

    private void makeRoomFor(String instanceId, Instant now) {
        Set<String> live = liveInstanceIds();
        removeExpired(now, live);
        if (servers.containsKey(instanceId) || servers.size() < CAPACITY) {
            return;
        }
        servers.values().stream()
            .min(Comparator.comparing((ConnectedServer server) -> live.contains(server.instanceId()))
                .thenComparing(ConnectedServer::lastSeen))
            .ifPresent(evicted -> servers.remove(evicted.instanceId()));
    }

    private void removeExpired(Instant now, Set<String> live) {
        Instant oldestAllowed = now.minus(EXPIRY);
        servers.values().removeIf(server -> !live.contains(server.instanceId()) && server.lastSeen().isBefore(oldestAllowed));
    }

    private Set<String> liveInstanceIds() {
        return liveNetwork.sessions().stream()
            .map(LiveNetworkSession::instanceId)
            .collect(Collectors.toUnmodifiableSet());
    }
}
