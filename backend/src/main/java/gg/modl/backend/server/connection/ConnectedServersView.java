package gg.modl.backend.server.connection;

import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.update.compat.PluginCompatibilityPolicy;
import gg.modl.backend.update.compat.RefusedServers;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ConnectedServersView {
    static final Duration POLLING_WINDOW = Duration.ofMinutes(3);

    private final ConnectedServerRegistry registry;
    private final LiveNetworkView liveNetwork;
    private final RefusedServers refusedServers;
    private final PluginCompatibilityPolicy compatibility;
    private final Clock clock;

    public List<ConnectedServer> connected() {
        Instant now = clock.instant();
        Instant pollingSince = now.minus(POLLING_WINDOW);
        Map<ServerId, LiveNetworkSession> live = liveNetwork.sessions().stream()
            .collect(Collectors.toMap(ServerId::of, session -> session, (first, second) -> second, LinkedHashMap::new));
        List<ConnectedServer> connected = new ArrayList<>();
        for (ConnectedServer reported : registry.reported()) {
            LiveNetworkSession session = live.remove(ServerId.of(reported));
            if (session != null) {
                connected.add(reported.withHub(session, now));
            } else if (reported.pollsSince(pollingSince)) {
                connected.add(reported);
            }
        }
        live.values().forEach(session -> connected.add(ConnectedServer.fromHub(session, now)));
        connected.replaceAll(server -> server.judgedBy(compatibility));
        refusedServers.current().stream()
            .filter(refused -> connected.stream().noneMatch(server -> server.identity().isBoot(refused.credential(), refused.bootId())))
            .map(ConnectedServer::refused)
            .toList()
            .forEach(connected::add);
        return List.copyOf(connected);
    }

    public String modlVersion() {
        return compatibility.serverVersion();
    }
}
