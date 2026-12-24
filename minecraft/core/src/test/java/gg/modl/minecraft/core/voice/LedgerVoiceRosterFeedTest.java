package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.mute.MuteLedger;
import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LedgerVoiceRosterFeedTest {
    private final VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
    private final MuteLedgers ledgers = MuteLedgers.unscheduled();
    private final UUID player = UUID.randomUUID();
    private final MuteLedger ledger = ledgers.create(player);

    LedgerVoiceRosterFeedTest() {
        ledgers.listen(new LedgerVoiceRosterFeed(roster, uuid -> uuid.equals(player) ? ledger : null));
    }

    @Test
    void aVoiceMuteEntersTheRosterWithItsEndAndLeavesWhenItEnds() {
        long end = System.currentTimeMillis() + 60_000;
        ledger.apply(mute("V1", end, false, true));

        assertEquals(end, roster.mutedUntil(player));

        ledger.end("V1");
        assertFalse(roster.isMuted(player, System.currentTimeMillis()));
    }

    @Test
    void aPermanentVoiceMuteIsPermanentInTheRosterAndAChatOnlyMuteNeverEntersIt() {
        ledger.apply(mute("C1", null, true, false));
        assertFalse(roster.isMuted(player, System.currentTimeMillis()));

        ledger.apply(mute("V1", null, false, true));
        assertEquals(VoiceMuteRoster.PERMANENT, roster.mutedUntil(player));
        assertTrue(roster.isMuted(player, System.currentTimeMillis()));
    }

    @Test
    void movingAMuteOffTheVoiceChannelLiftsItInVoice() {
        ledger.apply(mute("M1", null, true, true));

        ledger.changeChannels("M1", true, false);

        assertFalse(roster.isMuted(player, System.currentTimeMillis()));
    }

    private static SimplePunishment mute(String id, Long expiration, boolean chat, boolean voice) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false, chat, voice);
    }
}
