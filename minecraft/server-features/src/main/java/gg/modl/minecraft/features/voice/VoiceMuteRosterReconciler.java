package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.network.PageCollector;
import gg.modl.minecraft.core.util.Uuids;
import gg.modl.minecraft.core.voice.MemberVoiceSink;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class VoiceMuteRosterReconciler implements MemberVoiceSink {
    private final VoiceMuteRoster roster;
    private final PageCollector<List<VoiceMuteEntry>> pages = new PageCollector<>();
    private @Nullable String appliedEpoch;
    private long appliedRevision;

    public VoiceMuteRosterReconciler(VoiceMuteRoster roster) {
        this.roster = roster;
    }

    @Override
    public synchronized void roster(VoiceMuteRosterEvent event) {
        if (alreadyApplied(event)) return;
        pages.accept(event.getEpoch(), event.getRevision(), event.getPage(), event.getPageCount(), event.getEntriesList())
                .ifPresent(complete -> {
                    appliedEpoch = event.getEpoch();
                    appliedRevision = event.getRevision();
                    roster.replaceAll(mutes(complete));
                });
    }

    private boolean alreadyApplied(VoiceMuteRosterEvent event) {
        return event.getEpoch().equals(appliedEpoch) && Long.compareUnsigned(event.getRevision(), appliedRevision) <= 0;
    }

    private static Map<UUID, Long> mutes(List<List<VoiceMuteEntry>> pages) {
        Map<UUID, Long> mutes = new HashMap<>();
        for (List<VoiceMuteEntry> page : pages) {
            for (VoiceMuteEntry entry : page) {
                UUID player = Uuids.parse(entry.getMinecraftUuid());
                if (player != null) mutes.put(player, entry.hasUntilMs() ? entry.getUntilMs() : VoiceMuteRoster.PERMANENT);
            }
        }
        return mutes;
    }
}
