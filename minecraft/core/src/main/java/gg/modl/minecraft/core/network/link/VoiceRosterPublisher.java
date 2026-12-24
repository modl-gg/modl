package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

final class VoiceRosterPublisher {
    static final long COALESCE_MILLIS = 1_000L;
    static final long SNAPSHOT_MILLIS = 30_000L;
    static final int PAGE_SIZE = 512;
    static final int MAX_PAGES = 16;
    static final int MAX_ENTRIES = PAGE_SIZE * MAX_PAGES;
    private static final long NEVER = Long.MIN_VALUE;

    private final VoiceMuteRoster roster;
    private final Predicate<RealtimeEnvelope> sender;
    private final BooleanSupplier accepted;
    private final LongSupplier clock;
    private final PluginLogger logger;
    private final String epoch = newEpoch();
    private long revision;
    private long publishedRosterRevision = NEVER;
    private long publishedAt = NEVER;
    private boolean truncationNoticed;

    VoiceRosterPublisher(VoiceMuteRoster roster, Predicate<RealtimeEnvelope> sender, BooleanSupplier accepted,
                         LongSupplier clock, PluginLogger logger) {
        this.roster = roster;
        this.sender = sender;
        this.accepted = accepted;
        this.clock = clock;
        this.logger = logger;
    }

    synchronized void connected() {
        publishedRosterRevision = NEVER;
        publishedAt = NEVER;
        tick();
    }

    synchronized void disconnected() {
        publishedRosterRevision = NEVER;
    }

    synchronized void resend() {
        publishedAt = NEVER;
    }

    synchronized void tick() {
        if (!accepted.getAsBoolean()) return;
        long now = clock.getAsLong();
        long rosterRevision = roster.revision();
        boolean due = rosterRevision != publishedRosterRevision || publishedAt == NEVER || now - publishedAt >= SNAPSHOT_MILLIS;
        if (!due) return;
        publishedRosterRevision = publish(now) ? rosterRevision : NEVER;
        publishedAt = now;
    }

    String epoch() {
        return epoch;
    }

    private boolean publish(long now) {
        List<VoiceMuteEntry> entries = entries(now);
        int pageCount = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        long published = ++revision;
        for (int page = 0; page < pageCount; page++) {
            int from = page * PAGE_SIZE;
            VoiceMuteRosterEvent event = VoiceMuteRosterEvent.newBuilder()
                    .setEpoch(epoch)
                    .setRevision(published)
                    .setPage(page)
                    .setPageCount(pageCount)
                    .addAllEntries(entries.subList(Math.min(from, entries.size()), Math.min(entries.size(), from + PAGE_SIZE)))
                    .build();
            if (!sender.test(RealtimeEnvelope.newBuilder().setVoiceMuteRoster(event).build())) return false;
        }
        return true;
    }

    private List<VoiceMuteEntry> entries(long now) {
        List<VoiceMuteEntry> entries = new ArrayList<>();
        for (Map.Entry<UUID, Long> muted : roster.snapshot().entrySet()) {
            long until = muted.getValue();
            if (until <= now) continue;
            if (entries.size() >= MAX_ENTRIES) {
                noticeTruncation();
                break;
            }
            VoiceMuteEntry.Builder entry = VoiceMuteEntry.newBuilder().setMinecraftUuid(muted.getKey().toString());
            if (until != VoiceMuteRoster.PERMANENT) entry.setUntilMs(until);
            entries.add(entry.build());
        }
        return entries;
    }

    private void noticeTruncation() {
        if (truncationNoticed) return;
        truncationNoticed = true;
        logger.warning("[voice] More than " + MAX_ENTRIES + " online players are voice muted; members enforce the first "
                + MAX_ENTRIES + " until fewer are muted");
    }

    private static String newEpoch() {
        byte[] bytes = new byte[8];
        new SecureRandom().nextBytes(bytes);
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) hex.append(String.format("%02x", value & 0xff));
        return hex.toString();
    }
}
