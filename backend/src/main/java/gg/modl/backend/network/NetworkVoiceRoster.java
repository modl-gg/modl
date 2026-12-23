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
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

@Component
public class NetworkVoiceRoster {
    static final String SOURCE = "network";
    private static final String SLOT = "voice-roster:";
    private static final int EPOCH_BYTES = 8;

    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final VoiceMuteRosterCache rosters;
    private final PlayerPlacementIndex placements = new PlayerPlacementIndex();
    private final Map<String, Sent> sent = new HashMap<>();
    private final String epoch;
    private boolean dirty;

    public NetworkVoiceRoster(NetworkSessionRegistry registry, NetworkOutbound outbound, Clock clock) {
        this.registry = registry;
        this.outbound = outbound;
        this.rosters = new VoiceMuteRosterCache(clock);
        byte[] random = new byte[EPOCH_BYTES];
        new SecureRandom().nextBytes(random);
        this.epoch = HexFormat.of().formatHex(random);
    }

    synchronized void acceptRoster(NetworkSession core, VoiceMuteRosterEvent page) {
        dirty |= rosters.accept(core.connectionId(), core.coreIdentity(), core.instanceId(), page);
    }

    synchronized void acceptPlacements(String coreConnectionId, HostedPlayersEvent event) {
        dirty |= placements.apply(coreConnectionId, event);
    }

    synchronized void coreJoined(NetworkSession core) {
        dirty |= rosters.coreJoined(core.instanceId(), core.coreIdentity(), core.connectionId());
    }

    synchronized void coreClosed(String coreConnectionId) {
        rosters.coreClosed(coreConnectionId);
        dirty |= placements.forget(coreConnectionId);
    }

    synchronized void memberWelcomed(NetworkSession member) {
        sent.remove(member.connectionId());
        publishTo(member, rosters.merged(), true);
    }

    synchronized void memberClosed(String memberConnectionId) {
        sent.remove(memberConnectionId);
    }

    synchronized void publishIfChanged() {
        dirty |= rosters.retireDue();
        if (!dirty) {
            return;
        }
        dirty = false;
        Map<String, Long> merged = rosters.merged();
        for (NetworkSession member : registry.members()) {
            publishTo(member, merged, false);
        }
    }

    private void publishTo(NetworkSession member, Map<String, Long> merged, boolean always) {
        if (!member.subscribedTo(Topic.TOPIC_NETWORK_VOICE)) {
            return;
        }
        Map<String, Long> filtered = filteredFor(member, merged);
        Sent previous = sent.get(member.connectionId());
        if (!always && previous != null && previous.entries.equals(filtered)) {
            return;
        }
        long revision = previous == null ? 1 : previous.revision + 1;
        sent.put(member.connectionId(), new Sent(revision, filtered));
        List<VoiceMuteRosterEvent> pages = pages(filtered, revision);
        for (VoiceMuteRosterEvent page : pages) {
            outbound.sendLatest(member, SLOT + page.getPage(),
                outbound.prepare(RealtimeEnvelope.newBuilder().setVoiceMuteRoster(page).build()));
        }
    }

    private Map<String, Long> filteredFor(NetworkSession member, Map<String, Long> merged) {
        Set<String> placed = placements.playersOn(member.name());
        Map<String, Long> filtered = new TreeMap<>();
        merged.forEach((player, until) -> {
            if (placed.contains(player)) {
                filtered.put(player, until);
            }
        });
        return filtered;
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

    private record Sent(long revision, Map<String, Long> entries) {
    }
}
