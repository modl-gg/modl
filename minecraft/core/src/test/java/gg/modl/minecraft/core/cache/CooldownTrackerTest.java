package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.core.cache.CachedProfile.CooldownReservation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CooldownTrackerTest {
    private static final long WINDOW_MS = 60_000;

    private final CachedProfile.CooldownTracker cooldowns = new CachedProfile.CooldownTracker();

    @Test
    void aSecondAcquireWithinTheWindowIsRefused() {
        assertNotNull(cooldowns.tryAcquire("standing", WINDOW_MS));

        assertNull(cooldowns.tryAcquire("standing", WINDOW_MS));
        assertTrue(cooldowns.isOnCooldown("standing", WINDOW_MS));
        assertNotNull(cooldowns.tryAcquire("tclaim", WINDOW_MS));
    }

    @Test
    void aReleasedReservationCanBeAcquiredAgain() {
        CooldownReservation reservation = cooldowns.tryAcquire("standing", WINDOW_MS);
        assertNotNull(reservation);

        reservation.release();

        assertFalse(cooldowns.isOnCooldown("standing", WINDOW_MS));
        assertNotNull(cooldowns.tryAcquire("standing", WINDOW_MS));
    }

    @Test
    void releasingAnOldReservationLeavesANewerOneInPlace() {
        CooldownReservation first = cooldowns.tryAcquire("standing", WINDOW_MS);
        assertNotNull(first);
        first.release();
        assertNotNull(cooldowns.tryAcquire("standing", WINDOW_MS));

        first.release();

        assertTrue(cooldowns.isOnCooldown("standing", WINDOW_MS));
    }

    @Test
    void anExpiredCooldownIsAcquiredAgain() {
        assertNotNull(cooldowns.tryAcquire("standing", 0));

        assertNotNull(cooldowns.tryAcquire("standing", 0));
    }
}
