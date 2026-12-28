package gg.modl.backend.server.connection;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.network.NetworkLimits;
import gg.modl.backend.network.NetworkRolePolicy;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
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
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ConnectedServerRegistry {
    static final Duration EXPIRY = Duration.ofMinutes(10);
    static final int CAPACITY = NetworkLimits.MAX_REMEMBERED_SERVERS;

    private final Clock clock;
    private final LiveNetworkView liveNetwork;
    private final Map<ServerId, ConnectedServer> servers = new LinkedHashMap<>();

    public synchronized void recordStartup(String instanceId, ServerIdentity identity, ServerStartupReport report) {
        Instant now = clock.instant();
        ConnectedServer started = ConnectedServer.started(instanceId, identity, report, now);
        ServerId id = ServerId.of(started);
        makeRoomFor(id, identity.credential(), now);
        ConnectedServer earlierId = removeEarlierIdOf(id, identity);
        ConnectedServer known = servers.getOrDefault(id, earlierId);
        servers.put(id, known == null ? started : started.continuing(known));
    }

    private @Nullable ConnectedServer removeEarlierIdOf(ServerId id, ServerIdentity identity) {
        String bootId = identity.bootId();
        if (bootId == null) {
            return null;
        }
        Set<ServerId> live = liveIds();
        return servers.entrySet().stream()
            .filter(server -> !server.getKey().equals(id) && !live.contains(server.getKey())
                && server.getValue().identity().isBoot(identity.credential(), bootId))
            .map(Map.Entry::getKey)
            .findFirst()
            .map(servers::remove)
            .orElse(null);
    }

    public synchronized void recordHeartbeat(ServerIdentity identity, ServerHeartbeat heartbeat) {
        if (heartbeat.instanceId().isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        ServerId id = ServerId.of(identity.credential(),
            NetworkRolePolicy.roleOf(identity.credential(), ServerRole.SERVER_ROLE_CORE), heartbeat.instanceId());
        ConnectedServer known = servers.get(id);
        if (known != null) {
            servers.put(id, known.withHeartbeat(identity, heartbeat, now));
            return;
        }
        makeRoomFor(id, identity.credential(), now);
        servers.put(id, ConnectedServer.firstHeartbeat(id, identity, heartbeat, now));
    }

    @EventListener
    public void onClosed(RealtimeConnectionClosedEvent event) {
        RealtimePrincipal principal = event.state().isAuthenticated() ? event.state().getPrincipal() : null;
        MinecraftCredential credential = principal == null ? null : principal.credential();
        String instanceId = principal == null ? "" : ReportedText.clean(principal.serverInstanceId());
        if (principal != null && credential != null && !instanceId.isEmpty()) {
            ServerId id = ServerId.of(credential, NetworkRolePolicy.roleOf(credential, principal.role()), instanceId);
            recordDisconnect(id, credential, principal, event.state().getConnectedAt());
        }
    }

    private synchronized void recordDisconnect(ServerId id, MinecraftCredential credential, RealtimePrincipal principal,
                                               Instant connectedAt) {
        ConnectedServer known = servers.get(id);
        if (credential.isMemberOnly() && isSucceeded(id, known == null ? connectedAt : known.firstSeen())) {
            servers.remove(id);
            return;
        }
        Instant now = clock.instant();
        makeRoomFor(id, credential, now);
        servers.put(id, known == null ? ConnectedServer.disconnected(id, new ServerIdentity(credential, null), principal, now)
            : known.withLastConnection(principal, now));
    }

    private boolean isSucceeded(ServerId id, Instant firstSeen) {
        return servers.entrySet().stream().anyMatch(other -> other.getKey().hasTheKeyOf(id) && !other.getKey().equals(id)
            && other.getValue().firstSeen().isAfter(firstSeen));
    }

    public synchronized List<ConnectedServer> reported() {
        removeExpired(clock.instant(), liveIds());
        return List.copyOf(servers.values());
    }

    public boolean isLive(String instanceId, MinecraftCredential credential, ServerRole role) {
        return liveIds().contains(ServerId.of(credential, role, instanceId));
    }

    private void makeRoomFor(ServerId id, MinecraftCredential credential, Instant now) {
        Set<ServerId> live = liveIds();
        removeExpired(now, live);
        if (credential.isMemberOnly()) {
            servers.keySet().removeIf(earlier -> earlier.hasTheKeyOf(id) && !earlier.equals(id) && !live.contains(earlier));
        }
        if (servers.containsKey(id) || servers.size() < CAPACITY) {
            return;
        }
        servers.keySet().stream()
            .min(Comparator.comparing((ServerId known) -> live.contains(known))
                .thenComparing(known -> Objects.requireNonNull(servers.get(known)).lastSeen()))
            .ifPresent(servers::remove);
    }

    private void removeExpired(Instant now, Set<ServerId> live) {
        Instant oldestAllowed = now.minus(EXPIRY);
        servers.entrySet().removeIf(server -> !live.contains(server.getKey()) && server.getValue().lastSeen().isBefore(oldestAllowed));
    }

    private Set<ServerId> liveIds() {
        return liveNetwork.sessions().stream().map(ServerId::of).collect(Collectors.toUnmodifiableSet());
    }
}
