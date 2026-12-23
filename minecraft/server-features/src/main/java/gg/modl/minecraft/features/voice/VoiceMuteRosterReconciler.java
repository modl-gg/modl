package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.voice.MemberVoiceSink;
import gg.modl.minecraft.core.voice.VoiceExemptions;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.VoiceExemptionsEvent;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class VoiceMuteRosterReconciler implements MemberVoiceSink {
    private final VoiceMuteRoster roster;
    private final VoiceExemptions exemptions;
    private final Map<String, Applied> applied = new HashMap<>();
    private final Map<String, Assembly<Map<UUID, Long>>> assembling = new HashMap<>();
    private long exemptionsRevision = -1;
    private @Nullable Assembly<Set<UUID>> exemptionPages;

    public VoiceMuteRosterReconciler(VoiceMuteRoster roster, VoiceExemptions exemptions) {
        this.roster = roster;
        this.exemptions = exemptions;
    }

    @Override
    public synchronized void roster(VoiceMuteRosterEvent event) {
        String source = event.getSourceInstanceId();
        if (event.getRetired()) {
            boolean removed = applied.remove(source) != null;
            assembling.remove(source);
            if (removed) publish();
            return;
        }
        Applied current = applied.get(source);
        if (current != null && current.epoch.equals(event.getEpoch()) && event.getRevision() <= current.revision) return;
        Assembly<Map<UUID, Long>> pages = assembling.get(source);
        if (pages == null || !pages.sameRound(event.getEpoch(), event.getRevision())) {
            if (pages != null && pages.epoch.equals(event.getEpoch()) && pages.revision > event.getRevision()) return;
            pages = new Assembly<Map<UUID, Long>>(event.getEpoch(), event.getRevision(), event.getPageCount(),
                    new HashMap<UUID, Long>());
            assembling.put(source, pages);
        }
        if (!pages.accept(event.getPage(), event.getPageCount())) return;
        addEntries(pages.content, event.getEntriesList());
        if (!pages.complete()) return;
        assembling.remove(source);
        applied.put(source, new Applied(event.getEpoch(), event.getRevision(), pages.content));
        publish();
    }

    @Override
    public synchronized void exemptions(VoiceExemptionsEvent event) {
        if (event.getRevision() <= exemptionsRevision) return;
        Assembly<Set<UUID>> pages = exemptionPages;
        if (pages == null || pages.revision != event.getRevision()) {
            if (pages != null && pages.revision > event.getRevision()) return;
            pages = new Assembly<Set<UUID>>("", event.getRevision(), event.getPageCount(), new HashSet<UUID>());
            exemptionPages = pages;
        }
        if (!pages.accept(event.getPage(), event.getPageCount())) return;
        for (String uuid : event.getExemptUuidsList()) {
            UUID parsed = parse(uuid);
            if (parsed != null) pages.content.add(parsed);
        }
        if (!pages.complete()) return;
        exemptionPages = null;
        exemptionsRevision = event.getRevision();
        exemptions.replaceFlags(pages.content);
    }

    private void publish() {
        Map<UUID, Long> merged = new HashMap<>();
        for (Applied source : applied.values()) {
            for (Map.Entry<UUID, Long> entry : source.entries.entrySet()) {
                Long known = merged.get(entry.getKey());
                if (known == null || entry.getValue() > known) merged.put(entry.getKey(), entry.getValue());
            }
        }
        roster.replaceAll(merged);
    }

    private static void addEntries(Map<UUID, Long> into, List<VoiceMuteEntry> entries) {
        for (VoiceMuteEntry entry : entries) {
            UUID player = parse(entry.getMinecraftUuid());
            if (player == null) continue;
            into.put(player, entry.hasUntilMs() ? entry.getUntilMs() : VoiceMuteRoster.PERMANENT);
        }
    }

    private static @Nullable UUID parse(String uuid) {
        try {
            return UUID.fromString(uuid);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static final class Applied {
        private final String epoch;
        private final long revision;
        private final Map<UUID, Long> entries;

        private Applied(String epoch, long revision, Map<UUID, Long> entries) {
            this.epoch = epoch;
            this.revision = revision;
            this.entries = entries;
        }
    }

    private static final class Assembly<T> {
        private final String epoch;
        private final long revision;
        private final int pageCount;
        private final Set<Integer> received = new HashSet<>();
        private final T content;

        private Assembly(String epoch, long revision, int pageCount, T content) {
            this.epoch = epoch;
            this.revision = revision;
            this.pageCount = pageCount;
            this.content = content;
        }

        private boolean sameRound(String otherEpoch, long otherRevision) {
            return epoch.equals(otherEpoch) && revision == otherRevision;
        }

        private boolean accept(int page, int count) {
            return count == pageCount && page < pageCount && received.add(page);
        }

        private boolean complete() {
            return received.size() == pageCount;
        }
    }
}
