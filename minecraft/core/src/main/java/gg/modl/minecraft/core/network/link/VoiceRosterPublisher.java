package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.ChatMuteEntry;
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
    private static final long MILLIS_PER_PAGE = 50L;
    private static final long NEVER = Long.MIN_VALUE;

    private final VoiceMuteRoster roster;
    private final ChatMuteRoster chatMutes;
    private final Predicate<RealtimeEnvelope> sender;
    private final BooleanSupplier accepted;
    private final LongSupplier clock;
    private final PluginLogger logger;
    private final String epoch = newEpoch();
    private long revision;
    private long publishedRosterRevision = NEVER;
    private long publishedChatRevision = NEVER;
    private long publishedAt = NEVER;
    private int publishedPages = 1;
    private boolean truncationNoticed;
    private boolean skippedCommandsNoticed;

    VoiceRosterPublisher(VoiceMuteRoster roster, ChatMuteRoster chatMutes, Predicate<RealtimeEnvelope> sender,
                         BooleanSupplier accepted, LongSupplier clock, PluginLogger logger) {
        this.roster = roster;
        this.chatMutes = chatMutes;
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
        long chatRevision = chatMutes.revision();
        boolean changed = rosterRevision != publishedRosterRevision || chatRevision != publishedChatRevision;
        if (!changed && publishedAt != NEVER && now - publishedAt < SNAPSHOT_MILLIS) return;
        boolean sent = publish(now);
        publishedRosterRevision = sent ? rosterRevision : NEVER;
        publishedChatRevision = sent ? chatRevision : NEVER;
        publishedAt = now;
    }

    synchronized long millisUntilNextRound() {
        if (publishedAt == NEVER) return 0L;
        long gap = MILLIS_PER_PAGE * publishedPages;
        return Math.max(0L, Math.min(gap, publishedAt + gap - clock.getAsLong()));
    }

    String epoch() {
        return epoch;
    }

    private boolean publish(long now) {
        MuteRosterPages round = new MuteRosterPages();
        if (!round.addMutedCommands(chatMutes.mutedCommands())) noticeSkippedCommands();
        round.addVoiceMutes(voiceEntries(now));
        round.addChatMutes(chatEntries(now));
        if (!round.isComplete()) noticeTruncation();
        List<VoiceMuteRosterEvent.Builder> pages = round.pages();
        publishedPages = pages.size();
        long published = ++revision;
        for (int page = 0; page < pages.size(); page++) {
            VoiceMuteRosterEvent event = pages.get(page)
                    .setEpoch(epoch)
                    .setRevision(published)
                    .setPage(page)
                    .setPageCount(pages.size())
                    .build();
            if (!sender.test(RealtimeEnvelope.newBuilder().setVoiceMuteRoster(event).build())) return false;
        }
        return true;
    }

    private List<VoiceMuteEntry> voiceEntries(long now) {
        List<VoiceMuteEntry> entries = new ArrayList<>();
        for (Map.Entry<UUID, Long> muted : roster.snapshot().entrySet()) {
            long until = muted.getValue();
            if (until <= now) continue;
            VoiceMuteEntry.Builder entry = VoiceMuteEntry.newBuilder().setMinecraftUuid(muted.getKey().toString());
            if (until != VoiceMuteRoster.PERMANENT) entry.setUntilMs(until);
            entries.add(entry.build());
        }
        return entries;
    }

    private List<ChatMuteEntry> chatEntries(long now) {
        List<ChatMuteEntry> entries = new ArrayList<>();
        for (Map.Entry<UUID, SimplePunishment> muted : chatMutes.mutes().entrySet()) {
            Long until = muted.getValue().getExpiration();
            if (until == null || until > now) entries.add(ChatMuteProtos.toProto(muted.getKey(), muted.getValue()));
        }
        return entries;
    }

    private void noticeTruncation() {
        if (truncationNoticed) return;
        truncationNoticed = true;
        logger.warning("[network] Too many online players are muted to send every mute to the other servers. They block voice "
                + "chat and muted commands for the first ones until fewer are muted");
    }

    private void noticeSkippedCommands() {
        if (skippedCommandsNoticed) return;
        skippedCommandsNoticed = true;
        logger.warning("[network] Some commands in muted_commands in config.yml are not blocked on the other servers. They take the first "
                + MuteRosterPages.MAX_MUTED_COMMANDS + " commands, each at most " + MuteRosterPages.MAX_COMMAND_LENGTH + " characters long");
    }

    private static String newEpoch() {
        byte[] bytes = new byte[8];
        new SecureRandom().nextBytes(bytes);
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) hex.append(String.format("%02x", value & 0xff));
        return hex.toString();
    }
}
