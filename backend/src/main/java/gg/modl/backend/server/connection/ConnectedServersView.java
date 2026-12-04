package gg.modl.backend.server.connection;

import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.update.compat.CompatibilityOverview;
import gg.modl.backend.update.compat.PluginCompatibilityPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
    private final CompatibilityOverview compatibilityOverview;
    private final PluginCompatibilityPolicy compatibility;
    private final Clock clock;

    public List<ConnectedServer> connected() {
        Instant now = clock.instant();
        Instant pollingSince = now.minus(POLLING_WINDOW);
        Map<String, LiveNetworkSession> live = liveNetwork.sessions().stream()
            .collect(Collectors.toMap(LiveNetworkSession::instanceId, session -> session, (first, second) -> second, LinkedHashMap::new));
        Map<String, ConnectedServer> byInstance = new LinkedHashMap<>();
        for (ConnectedServer reported : registry.reported()) {
            LiveNetworkSession session = live.remove(reported.instanceId());
            if (session != null) {
                byInstance.put(reported.instanceId(), reported.withHub(session, now));
            } else if (reported.pollsSince(pollingSince)) {
                byInstance.put(reported.instanceId(), reported);
            }
        }
        live.values().forEach(session -> byInstance.put(session.instanceId(), ConnectedServer.fromHub(session, now)));
        byInstance.replaceAll((instanceId, server) -> server.judgedBy(compatibility));
        compatibilityOverview.refusedServers()
            .forEach(refused -> byInstance.putIfAbsent(refused.bootId(), ConnectedServer.refused(refused)));
        return List.copyOf(byInstance.values());
    }

    public String modlVersion() {
        return compatibility.serverVersion();
    }
}
