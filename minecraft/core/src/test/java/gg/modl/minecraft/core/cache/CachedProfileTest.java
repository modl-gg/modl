package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void anExpiredBanIsClearedAndAPermanentOneIsKept() {
        profile.setActiveBan(ban("expired", System.currentTimeMillis() - ONE_HOUR));

        assertFalse(profile.isBanned());

        SimplePunishment permanent = ban("permanent", null);
        profile.setActiveBan(permanent);

        assertSame(permanent, profile.currentBan());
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
    void endingAnotherPunishmentLeavesTheCachedOnesAlone() {
        SimplePunishment active = mute("mute-id", null);
        SimplePunishment banned = ban("ban-id", null);
        profile.mutes().apply(active);
        profile.setActiveBan(banned);

        profile.endPunishment("other-id");

        assertSame(active, profile.mutes().held(MuteSlot.CHAT));
        assertSame(banned, profile.getActiveBan());

        profile.endPunishment("mute-id");

        assertNull(profile.mutes().held(MuteSlot.CHAT));
        assertSame(banned, profile.getActiveBan());
    }

    @Test
    void aDurationChangeReplacesTheMatchingPunishmentWithANewExpiry() {
        Long originalExpiry = System.currentTimeMillis() + ONE_HOUR;
        SimplePunishment active = mute("mute-id", originalExpiry);
        SimplePunishment banned = ban("ban-id", null);
        profile.mutes().apply(active);
        profile.setActiveBan(banned);
        long changedAt = System.currentTimeMillis();

        profile.changePunishmentDuration("mute-id", 2 * ONE_HOUR, changedAt);

        SimplePunishment changed = profile.mutes().held(MuteSlot.CHAT);
        assertNotSame(active, changed);
        assertEquals(changedAt + 2 * ONE_HOUR, changed.getExpiration());
        assertEquals("mute-id", changed.getId());
        assertEquals(originalExpiry, active.getExpiration());
        assertSame(banned, profile.getActiveBan());
    }

    @Test
    void aDurationChangeToPermanentClearsTheBanExpiryAndLeavesOtherIdsAlone() {
        SimplePunishment active = mute("mute-id", System.currentTimeMillis() + ONE_HOUR);
        SimplePunishment banned = ban("ban-id", System.currentTimeMillis() + ONE_HOUR);
        profile.mutes().apply(active);
        profile.setActiveBan(banned);

        profile.changePunishmentDuration("ban-id", 0L, System.currentTimeMillis());

        assertNotSame(banned, profile.getActiveBan());
        assertNull(profile.getActiveBan().getExpiration());
        assertTrue(profile.isBanned());
        assertSame(active, profile.mutes().held(MuteSlot.CHAT));

        profile.changePunishmentDuration("other-id", ONE_HOUR, System.currentTimeMillis());

        assertSame(active, profile.mutes().held(MuteSlot.CHAT));
        assertNull(profile.getActiveBan().getExpiration());
    }

    private static SimplePunishment mute(String id, Long expiration) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false, true, false);
    }

    private static SimplePunishment ban(String id, Long expiration) {
        return new SimplePunishment("BAN", "BAN", expiration, "Cheating", id, null, null, null, true, 2, false, true, false);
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
