package gg.modl.backend.network;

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
import org.springframework.stereotype.Component;

@Component
public class NetworkVoiceRoster {
    static final String SOURCE = "network";
    private static final String SLOT = "voice-roster:";
    private static final int EPOCH_BYTES = 8;

    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final VoiceMuteRosterCache rosters;
    private final PlayerPlacementIndex placements;
    private final Map<String, Map<String, Long>> sent = new HashMap<>();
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

    synchronized void acceptPlacements(NetworkSession core, HostedPlayersEvent event) {
        dirty |= placements.apply(core, event);
    }

    synchronized void coreJoined(NetworkSession core) {
        dirty |= rosters.coreJoined(core.instanceId(), core.coreIdentity(), core.connectionId());
        dirty |= placements.coreJoined(core);
    }

    synchronized void coreClosed(String coreConnectionId) {
        rosters.coreClosed(coreConnectionId);
        placements.coreClosed(coreConnectionId);
    }

    synchronized void memberWelcomed(NetworkSession member) {
        sent.remove(member.connectionId());
        if (settled()) {
            publishTo(member, placements.byServer(rosters.merged()));
        } else {
            dirty = true;
        }
    }

    synchronized void memberClosed(String memberConnectionId) {
        sent.remove(memberConnectionId);
    }

    synchronized void publishIfChanged() {
        dirty |= rosters.retireDue();
        dirty |= placements.retireDue();
        if (!dirty || !settled()) {
            return;
        }
        dirty = false;
        Map<String, Map<String, Long>> byServer = placements.byServer(rosters.merged());
        for (NetworkSession member : registry.members()) {
            publishTo(member, byServer);
        }
    }

    private boolean settled() {
        List<NetworkSession> voiceCores = registry.cores().stream()
            .filter(core -> core.subscribedTo(Topic.TOPIC_NETWORK_VOICE))
            .toList();
        if (voiceCores.isEmpty() && !placements.hasSources()) {
            return published;
        }
        return voiceCores.stream().allMatch(core -> placements.isSettled(core.instanceId()) && rosters.hasRoster(core.instanceId()));
    }

    private void publishTo(NetworkSession member, Map<String, Map<String, Long>> byServer) {
        if (!member.subscribedTo(Topic.TOPIC_NETWORK_VOICE)) {
            return;
        }
        Map<String, Long> entries = byServer.getOrDefault(PlayerPlacementIndex.normalized(member.name()), Map.of());
        if (entries.equals(sent.get(member.connectionId()))) {
            return;
        }
        sent.put(member.connectionId(), entries);
        published = true;
        long round = ++revision;
        for (VoiceMuteRosterEvent page : pages(entries, round)) {
            outbound.sendLatest(member, SLOT + page.getPage(),
                outbound.prepare(RealtimeEnvelope.newBuilder().setVoiceMuteRoster(page).build()));
        }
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
}
