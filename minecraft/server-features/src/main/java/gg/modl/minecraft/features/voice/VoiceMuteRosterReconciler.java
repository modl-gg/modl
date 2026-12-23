package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.voice.MemberVoiceSink;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class VoiceMuteRosterReconciler implements MemberVoiceSink {
    private final VoiceMuteRoster roster;
    private String appliedEpoch = "";
    private long appliedRevision = -1;
    private @Nullable Round assembling;

    public VoiceMuteRosterReconciler(VoiceMuteRoster roster) {
        this.roster = roster;
    }

    @Override
    public synchronized void roster(VoiceMuteRosterEvent event) {
        if (appliedEpoch.equals(event.getEpoch()) && event.getRevision() <= appliedRevision) return;
        Round round = assembling;
        if (round == null || !round.sameRound(event)) {
            if (round != null && round.epoch.equals(event.getEpoch()) && round.revision > event.getRevision()) return;
            round = new Round(event.getEpoch(), event.getRevision(), event.getPageCount());
            assembling = round;
        }
        if (!round.accept(event)) return;
        assembling = null;
        appliedEpoch = round.epoch;
        appliedRevision = round.revision;
        roster.replaceAll(round.entries);
    }

    private static @Nullable UUID parse(String uuid) {
        try {
            return UUID.fromString(uuid);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static final class Round {
        private final String epoch;
        private final long revision;
        private final int pageCount;
        private final Set<Integer> received = new HashSet<>();
        private final Map<UUID, Long> entries = new HashMap<>();

        private Round(String epoch, long revision, int pageCount) {
            this.epoch = epoch;
            this.revision = revision;
            this.pageCount = pageCount;
        }

        private boolean sameRound(VoiceMuteRosterEvent event) {
            return epoch.equals(event.getEpoch()) && revision == event.getRevision();
        }

        private boolean accept(VoiceMuteRosterEvent event) {
            if (event.getPageCount() != pageCount || event.getPage() >= pageCount || !received.add(event.getPage())) {
                return false;
            }
            for (VoiceMuteEntry entry : event.getEntriesList()) {
                UUID player = parse(entry.getMinecraftUuid());
                if (player != null) entries.put(player, entry.hasUntilMs() ? entry.getUntilMs() : VoiceMuteRoster.PERMANENT);
            }
            return received.size() == pageCount;
        }
    }
}
