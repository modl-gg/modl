package gg.modl.backend.server.connection;

import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.update.compat.PluginReports;
import gg.modl.backend.update.compat.RefusedServers;
import gg.modl.backend.update.compat.RefusedServers.RefusedServer;
import gg.modl.update.plugin.PluginUpdateReport;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class KnownServers {
    private final ConnectedServerRegistry registry;
    private final LiveNetworkView liveNetwork;
    private final RefusedServers refusedServers;
    private final PluginReports reports;
    private final Clock clock;

    public List<KnownServer> current() {
        List<KnownServer> every = everyBoot();
        List<KnownServer> servers = new ArrayList<>();
        for (KnownServer server : every) {
            if (every.stream().noneMatch(other -> other.replaces(server))) {
                servers.add(server.name().isEmpty() ? server.named(earlierNameOf(server, every)) : server);
            }
        }
        return List.copyOf(servers);
    }

    private List<KnownServer> everyBoot() {
        Instant now = clock.instant();
        Instant pollingSince = now.minus(ConnectedServersView.POLLING_WINDOW);
        Map<ServerId, ConnectedServer> reported = registry.reported().stream()
            .collect(Collectors.toMap(ServerId::of, Function.identity(), (first, second) -> second, LinkedHashMap::new));
        Map<ServerId, LiveNetworkSession> connected = liveNetwork.sessions().stream()
            .collect(Collectors.toMap(ServerId::of, Function.identity(),
                BinaryOperator.maxBy(Comparator.comparing(LiveNetworkSession::connectedAt)), LinkedHashMap::new));
        List<KnownServer> every = new ArrayList<>();
        connected.forEach((id, live) -> every.add(live(live, reported.remove(id), now)));
        for (RefusedServer refused : refusedServers.current()) {
            reported.values().removeIf(server -> server.identity().isBoot(refused.credential(), refused.bootId()));
            every.add(KnownServer.refused(refused, refusedServers.stillCalls(refused)));
        }
        reported.values().forEach(server ->
            every.add(KnownServer.reported(server, server.pollsSince(pollingSince), reportOf(server).orElse(null))));
        return every;
    }

    private KnownServer live(LiveNetworkSession live, @Nullable ConnectedServer reported, Instant now) {
        PluginUpdateReport update = live.update() != null || reported == null ? live.update()
            : reportOf(reported).orElse(null);
        return KnownServer.live(live, reported, update, now);
    }

    private Optional<PluginUpdateReport> reportOf(ConnectedServer server) {
        String bootId = server.identity().bootId();
        return bootId == null ? Optional.empty() : reports.of(server.identity().credential(), bootId);
    }

    private static String earlierNameOf(KnownServer server, List<KnownServer> every) {
        return every.stream()
            .filter(earlier -> !earlier.name().isEmpty() && server.replaces(earlier))
            .map(KnownServer::name)
            .findFirst()
            .orElse("");
    }
}
