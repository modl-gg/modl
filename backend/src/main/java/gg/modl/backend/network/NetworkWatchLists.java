package gg.modl.backend.network;

import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NetworkWatchLists {
    private static final String SLOT = "live-watch-list";

    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final NetworkVoiceRoster voiceRoster;
    private final HostedPlayerIndex hostedPlayers;
    private final Map<String, WatchList> sent = new HashMap<>();
    private WatchList latest = WatchList.EMPTY;
    private long revision;

    public boolean hosts(String playerUuid) {
        return hostOf(playerUuid).isPresent();
    }

    public synchronized void publish(List<String> watchedUuids, boolean everyone) {
        latest = new WatchList(new LinkedHashSet<>(watchedUuids), everyone);
        Map<String, Set<String>> byConnection = new HashMap<>();
        if (!everyone) {
            for (String uuid : latest.watched()) {
                hostOf(uuid).ifPresent(host -> byConnection.computeIfAbsent(host.connectionId(), ignored -> new LinkedHashSet<>()).add(uuid));
            }
        }
        List<NetworkSession> connected = Stream.concat(registry.members().stream(), registry.cores().stream()).toList();
        sent.keySet().retainAll(connected.stream().map(NetworkSession::connectionId).toList());
        connected.forEach(session -> send(session, new WatchList(byConnection.getOrDefault(session.connectionId(), Set.of()), everyone)));
    }

    synchronized void welcomed(NetworkSession session) {
        sent.remove(session.connectionId());
        Set<String> hosted = new LinkedHashSet<>();
        if (!latest.everyone()) {
            for (String uuid : latest.watched()) {
                if (hostOf(uuid).filter(host -> host.connectionId().equals(session.connectionId())).isPresent()) {
                    hosted.add(uuid);
                }
            }
        }
        send(session, new WatchList(hosted, latest.everyone()));
    }

    synchronized void closed(String connectionId) {
        sent.remove(connectionId);
    }

    Optional<NetworkSession> hostOf(String playerUuid) {
        Optional<String> placement = voiceRoster.placementOf(playerUuid);
        if (placement.isPresent()) {
            return registry.memberNamed(placement.get());
        }
        List<String> listening = registry.cores().stream()
            .filter(NetworkSession::hearsItsOwnPlayers)
            .map(NetworkSession::connectionId)
            .toList();
        return hostedPlayers.coreHosting(playerUuid, listening).flatMap(registry::get);
    }

    private void send(NetworkSession session, WatchList list) {
        if (!session.subscribedTo(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS)
            || list.equals(sent.getOrDefault(session.connectionId(), WatchList.EMPTY))) {
            return;
        }
        sent.put(session.connectionId(), list);
        outbound.sendLatest(session, SLOT, outbound.prepare(RealtimeEnvelope.newBuilder()
            .setLiveWatchList(LiveWatchListEvent.newBuilder()
                .setRevision(++revision)
                .addAllWatchedUuids(list.watched())
                .setEveryone(list.everyone()))
            .build()));
    }

    private record WatchList(Set<String> watched, boolean everyone) {
        private static final WatchList EMPTY = new WatchList(Set.of(), false);
    }
}
