package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.api.SimplePunishment;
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

    private final CachedProfile profile = new CachedProfile(UUID.randomUUID(), PlayerConnection.of(new Object()));

    @Test
    void anExpiredMuteIsClearedAndAnUnexpiredOneIsKept() {
        profile.setActiveMute(mute("expired", System.currentTimeMillis() - ONE_HOUR));

        assertNull(profile.currentMute());
        assertNull(profile.getActiveMute());

        SimplePunishment active = mute("active", System.currentTimeMillis() + ONE_HOUR);
        profile.setActiveMute(active);

        assertSame(active, profile.currentMute());
        assertTrue(profile.isMuted());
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
        profile.setActiveMute(new ReplacedWhileChecked(() -> profile.setActiveMute(replacement)));

        assertNull(profile.currentMute());
        assertSame(replacement, profile.getActiveMute());
        assertTrue(profile.isMuted());
    }

    @Test
    void endingAPunishmentLeavesAMuteSetMeanwhileInPlace() {
        SimplePunishment replacement = mute("new", System.currentTimeMillis() + ONE_HOUR);
        profile.setActiveMute(new ReplacedWhileChecked(() -> profile.setActiveMute(replacement)));

        profile.endPunishment(ReplacedWhileChecked.ID);

        assertSame(replacement, profile.getActiveMute());
    }

    @Test
    void endingAnotherPunishmentLeavesTheCachedOnesAlone() {
        SimplePunishment active = mute("mute-id", null);
        SimplePunishment banned = ban("ban-id", null);
        profile.setActiveMute(active);
        profile.setActiveBan(banned);

        profile.endPunishment("other-id");

        assertSame(active, profile.getActiveMute());
        assertSame(banned, profile.getActiveBan());

        profile.endPunishment("mute-id");

        assertNull(profile.getActiveMute());
        assertSame(banned, profile.getActiveBan());
    }

    @Test
    void aDurationChangeReplacesTheMatchingPunishmentWithANewExpiry() {
        Long originalExpiry = System.currentTimeMillis() + ONE_HOUR;
        SimplePunishment active = mute("mute-id", originalExpiry);
        SimplePunishment banned = ban("ban-id", null);
        profile.setActiveMute(active);
        profile.setActiveBan(banned);
        long changedAt = System.currentTimeMillis();

        profile.changePunishmentDuration("mute-id", 2 * ONE_HOUR, changedAt);

        SimplePunishment changed = profile.getActiveMute();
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
        profile.setActiveMute(active);
        profile.setActiveBan(banned);

        profile.changePunishmentDuration("ban-id", 0L, System.currentTimeMillis());

        assertNotSame(banned, profile.getActiveBan());
        assertNull(profile.getActiveBan().getExpiration());
        assertTrue(profile.isBanned());
        assertSame(active, profile.getActiveMute());

        profile.changePunishmentDuration("other-id", ONE_HOUR, System.currentTimeMillis());

        assertSame(active, profile.getActiveMute());
        assertNull(profile.getActiveBan().getExpiration());
    }

    private static SimplePunishment mute(String id, Long expiration) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false);
    }

    private static SimplePunishment ban(String id, Long expiration) {
        return new SimplePunishment("BAN", "BAN", expiration, "Cheating", id, null, null, null, true, 2, false);
    }

    private static final class ReplacedWhileChecked extends SimplePunishment {
        private static final String ID = "old";

        private final Runnable concurrentWrite;

        private ReplacedWhileChecked(Runnable concurrentWrite) {
            super("MUTE", "MUTE", 1L, "Spam", ID, null, null, null, true, 1, false);
            this.concurrentWrite = concurrentWrite;
        }

        @Override
        public boolean isExpired() {
            concurrentWrite.run();
            return true;
        }

        @Override
        public String getId() {
            concurrentWrite.run();
            return ID;
        }
    }
}
