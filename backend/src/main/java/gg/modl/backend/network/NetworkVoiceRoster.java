package gg.modl.backend.network;

import gg.modl.backend.voice.service.PlayerPlacements;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class NetworkVoiceRoster implements PlayerPlacements {
    static final String SOURCE = "network";
    private static final String SLOT = "voice-roster:";
    private static final int EPOCH_BYTES = 8;

    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final VoiceMuteRosterCache rosters;
    private final PlayerPlacementIndex placements;
    private final Map<String, Map<String, Long>> sent = new HashMap<>();
    private final Object delivery = new Object();
    private final String epoch;
    private long revision;
    private boolean dirty;
    private boolean published;

    public NetworkVoiceRoster(NetworkSessionRegistry registry, NetworkOutbound outbound, Clock clock) {
        this.registry = registry;
        this.outbound = outbound;
        this.rosters = new VoiceMuteRosterCache(clock);
        this.placements = new PlayerPlacementIndex(clock);
        byte[] random = new byte[EPOCH_BYTES];
        new SecureRandom().nextBytes(random);
        this.epoch = HexFormat.of().formatHex(random);
    }

    synchronized void acceptRoster(NetworkSession core, VoiceMuteRosterEvent page) {
        dirty |= rosters.accept(core.connectionId(), core.coreIdentity(), core.instanceId(), page);
    }

    synchronized void acceptPlacements(NetworkSession core, HostedPlayersEvent event, List<String> unplacedUuids) {
        if (core.hearsItsOwnPlayers()) {
            return;
        }
        dirty |= placements.apply(core, event, unplacedUuids);
    }

    synchronized void coreJoined(NetworkSession core) {
        if (core.hearsItsOwnPlayers()) {
            return;
        }
        dirty |= rosters.coreJoined(core.instanceId(), core.coreIdentity(), core.connectionId());
        dirty |= placements.coreJoined(core);
    }

    public synchronized Optional<String> placementOf(String playerUuid) {
        return placements.serverOf(playerUuid);
    }

    @Override
    public synchronized boolean placedOn(String playerUuid, String serverName) {
        return placements.serverOf(playerUuid).filter(PlayerPlacementIndex.normalized(serverName)::equals).isPresent();
    }

    @Override
    public synchronized boolean recentlyPlacedOn(String playerUuid, String serverName) {
        return placedOn(playerUuid, serverName) || placements.recentlyOn(playerUuid, serverName);
    }

    synchronized void coreClosed(String coreConnectionId) {
        rosters.coreClosed(coreConnectionId);
        placements.coreClosed(coreConnectionId);
    }

    synchronized void memberWelcomed(NetworkSession member) {
        sent.remove(member.connectionId());
        dirty = true;
    }

    synchronized void memberClosed(String memberConnectionId) {
        sent.remove(memberConnectionId);
    }

    void publishIfChanged() {
        synchronized (delivery) {
            for (Delivery page : changedPages()) {
                outbound.sendLatest(page.member(), SLOT + page.event().getPage(),
                    outbound.prepare(RealtimeEnvelope.newBuilder().setVoiceMuteRoster(page.event()).build()));
            }
        }
    }

    private synchronized List<Delivery> changedPages() {
        dirty |= rosters.retireDue();
        dirty |= placements.retireDue();
        if (!dirty || !settled()) {
            return List.of();
        }
        dirty = false;
        Map<String, Map<String, Long>> byServer = placements.byServer(rosters.merged());
        List<Delivery> deliveries = new ArrayList<>();
        for (NetworkSession member : registry.members()) {
            changedPagesFor(member, byServer).forEach(page -> deliveries.add(new Delivery(member, page)));
        }
        return List.copyOf(deliveries);
    }

    private boolean settled() {
        List<NetworkSession> voiceCores = registry.cores().stream()
            .filter(core -> core.subscribedTo(Topic.TOPIC_NETWORK_VOICE) && !core.hearsItsOwnPlayers())
            .toList();
        if (voiceCores.isEmpty() && !placements.hasSources()) {
            return published;
        }
        return voiceCores.stream().allMatch(core -> placements.isSettled(core.instanceId()) && rosters.hasRoster(core.instanceId()));
    }

    private List<VoiceMuteRosterEvent> changedPagesFor(NetworkSession member, Map<String, Map<String, Long>> byServer) {
        if (!member.subscribedTo(Topic.TOPIC_NETWORK_VOICE)) {
            return List.of();
        }
        Map<String, Long> entries = byServer.getOrDefault(PlayerPlacementIndex.normalized(member.name()), Map.of());
        if (entries.equals(sent.get(member.connectionId()))) {
            return List.of();
        }
        sent.put(member.connectionId(), entries);
        published = true;
        return pages(entries, ++revision);
    }

    private List<VoiceMuteRosterEvent> pages(Map<String, Long> entries, long revision) {
        List<List<VoiceMuteEntry>> chunks = new ArrayList<>();
        List<VoiceMuteEntry> current = new ArrayList<>();
        for (Map.Entry<String, Long> entry : entries.entrySet()) {
            if (chunks.size() == NetworkLimits.VOICE_ROSTER_MAX_PAGES) {
                break;
            }
            VoiceMuteEntry.Builder mute = VoiceMuteEntry.newBuilder().setMinecraftUuid(entry.getKey());
            if (entry.getValue() != VoiceMuteRosterCache.PERMANENT) {
                mute.setUntilMs(entry.getValue());
            }
            current.add(mute.build());
            if (current.size() == NetworkLimits.VOICE_ROSTER_PAGE_SIZE) {
                chunks.add(current);
                current = new ArrayList<>();
            }
        }
        if ((!current.isEmpty() && chunks.size() < NetworkLimits.VOICE_ROSTER_MAX_PAGES) || chunks.isEmpty()) {
            chunks.add(current);
        }
        List<VoiceMuteRosterEvent> pages = new ArrayList<>();
        for (int page = 0; page < chunks.size(); page++) {
            pages.add(VoiceMuteRosterEvent.newBuilder()
                .setSourceInstanceId(SOURCE)
                .setEpoch(epoch)
                .setRevision(revision)
                .setPage(page)
                .setPageCount(chunks.size())
                .addAllEntries(chunks.get(page))
                .build());
        }
        return pages;
    }

    private record Delivery(NetworkSession member, VoiceMuteRosterEvent event) {
    }
}
