package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.SimplePunishment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LedgerChatMuteFeedTest {
    private final ChatMuteRoster roster = new ChatMuteRoster();
    private final MuteLedgers ledgers = MuteLedgers.unscheduled();
    private final UUID player = UUID.randomUUID();
    private final MuteLedger ledger = ledgers.create(player);

    LedgerChatMuteFeedTest() {
        ledgers.listen(new LedgerChatMuteFeed(roster, uuid -> uuid.equals(player) ? ledger : null));
    }

    @AfterEach
    void close() {
        ledgers.close();
    }

    @Test
    void aChatMuteEntersTheRosterAndLeavesWhenItEnds() {
        AtomicInteger changes = new AtomicInteger();
        roster.onChange(changes::incrementAndGet);
        ledger.apply(mute("C1", null, true, false));

        assertEquals("C1", roster.muteOf(player).getId());
        assertTrue(changes.get() > 0);

        ledger.end("C1");
        assertNull(roster.muteOf(player));
        assertTrue(roster.mutes().isEmpty());
    }

    @Test
    void aVoiceOnlyMuteNeverEntersTheRoster() {
        ledger.apply(mute("V1", null, false, true));

        assertTrue(roster.mutes().isEmpty());
    }

    @Test
    void anExpiredMuteNoLongerCountsEvenWhenNothingRemovedIt() {
        roster.mute(player, mute("C1", System.currentTimeMillis() - 1, true, false));

        assertNull(roster.muteOf(player));
    }

    private static SimplePunishment mute(String id, Long expiration, boolean chat, boolean voice) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false, chat, voice);
    }
}
