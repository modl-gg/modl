package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CachedProfileTest {
    private static final long ONE_HOUR = 60L * 60L * 1000L;

    private final UUID uuid = UUID.randomUUID();
    private final CachedProfile profile = new CachedProfile(uuid, PlayerConnection.of(new Object()),
            MuteLedgers.unscheduled().create(uuid));

    @Test
    void anExpiredMuteIsClearedAndAnUnexpiredOneIsKept() {
        profile.mutes().apply(mute("expired", System.currentTimeMillis() - ONE_HOUR));

        assertNull(profile.mutes().chat());
        assertNull(profile.mutes().held(MuteSlot.CHAT));

        SimplePunishment active = mute("active", System.currentTimeMillis() + ONE_HOUR);
        profile.mutes().apply(active);

        assertSame(active, profile.mutes().chat());
        assertTrue(profile.mutes().isChatMuted());
    }

    @Test
    void aMuteSetWhileAnExpiredOneIsBeingClearedSurvives() {
        SimplePunishment replacement = mute("new", System.currentTimeMillis() + ONE_HOUR);
        profile.mutes().apply(new ReplacedWhileChecked(() -> profile.mutes().apply(replacement)));

        assertSame(replacement, profile.mutes().chat());
        assertSame(replacement, profile.mutes().held(MuteSlot.CHAT));
        assertTrue(profile.mutes().isChatMuted());
    }

    @Test
    void endingAPunishmentLeavesAMuteSetMeanwhileInPlace() {
        SimplePunishment replacement = mute("new", System.currentTimeMillis() + ONE_HOUR);
        profile.mutes().apply(mute(ReplacedWhileChecked.ID, System.currentTimeMillis() + ONE_HOUR));
        profile.mutes().apply(replacement);

        profile.endPunishment(ReplacedWhileChecked.ID);

        assertSame(replacement, profile.mutes().held(MuteSlot.CHAT));
    }

    @Test
    void endingAnotherPunishmentLeavesTheMuteAlone() {
        SimplePunishment active = mute("mute-id", null);
        profile.mutes().apply(active);

        profile.endPunishment("other-id");

        assertSame(active, profile.mutes().held(MuteSlot.CHAT));

        profile.endPunishment("mute-id");

        assertNull(profile.mutes().held(MuteSlot.CHAT));
    }

    @Test
    void anExpiryChangeReplacesTheMatchingMute() {
        Long originalExpiry = System.currentTimeMillis() + ONE_HOUR;
        SimplePunishment active = mute("mute-id", originalExpiry);
        profile.mutes().apply(active);
        long newExpiry = originalExpiry + ONE_HOUR;

        profile.changePunishmentExpiry("mute-id", newExpiry);

        SimplePunishment changed = profile.mutes().held(MuteSlot.CHAT);
        assertNotSame(active, changed);
        assertEquals(newExpiry, changed.getExpiration());
        assertEquals("mute-id", changed.getId());
        assertEquals(originalExpiry, active.getExpiration());
    }

    @Test
    void anExpiryChangeToPermanentClearsTheExpiryAndLeavesOtherIdsAlone() {
        SimplePunishment active = mute("mute-id", System.currentTimeMillis() + ONE_HOUR);
        profile.mutes().apply(active);

        profile.changePunishmentExpiry("other-id", null);

        assertSame(active, profile.mutes().held(MuteSlot.CHAT));

        profile.changePunishmentExpiry("mute-id", null);

        assertNull(profile.mutes().held(MuteSlot.CHAT).getExpiration());
        assertTrue(profile.mutes().isChatMuted());
    }

    private static SimplePunishment mute(String id, Long expiration) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false, true, false);
    }

    private static final class ReplacedWhileChecked extends SimplePunishment {
        private static final String ID = "old";

        private final Runnable concurrentWrite;
        private boolean written;

        private ReplacedWhileChecked(Runnable concurrentWrite) {
            super("MUTE", "MUTE", 1L, "Spam", ID, null, null, null, true, 1, false, true, false);
            this.concurrentWrite = concurrentWrite;
        }

        @Override
        public boolean isExpired() {
            if (!written) {
                written = true;
                concurrentWrite.run();
            }
            return true;
        }
    }
}
