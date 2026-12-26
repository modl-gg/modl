package gg.modl.minecraft.core.cache;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class PlayerCooldownsTest {
    private static final long WINDOW_MS = 60_000;
    private static final UUID PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
    private static final UUID OTHER_PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
    private static final UUID THIRD_PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174002");

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final PlayerCooldowns cooldowns = new PlayerCooldowns(now::get);

    @Test
    void aSecondUseWithinTheWindowIsRefusedForThatPlayerAndKeyOnly() {
        assertNotNull(cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS));
        now.addAndGet(WINDOW_MS - 1);

        assertNull(cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS));
        assertEquals(1, cooldowns.remainingMs(PLAYER, "standing", WINDOW_MS));
        assertNotNull(cooldowns.tryAcquire(PLAYER, "tclaim", WINDOW_MS));
        assertNotNull(cooldowns.tryAcquire(OTHER_PLAYER, "standing", WINDOW_MS));
    }

    @Test
    void theCooldownEndsWithItsWindow() {
        cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS);
        now.addAndGet(WINDOW_MS);

        assertEquals(0, cooldowns.remainingMs(PLAYER, "standing", WINDOW_MS));
        assertNotNull(cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS));
        assertEquals(WINDOW_MS, cooldowns.remainingMs(PLAYER, "standing", WINDOW_MS));
    }

    @Test
    void aChangedWindowAppliesToTheLastUse() {
        cooldowns.tryAcquire(PLAYER, "slow_mode", 5_000);
        now.addAndGet(6_000);

        assertEquals(0, cooldowns.remainingMs(PLAYER, "slow_mode", 5_000));
        assertEquals(4_000, cooldowns.remainingMs(PLAYER, "slow_mode", 10_000));
        assertNull(cooldowns.tryAcquire(PLAYER, "slow_mode", 10_000));
    }

    @Test
    void aReleasedUseIsForgotten() {
        CooldownReservation reservation = cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS);
        assertNotNull(reservation);

        reservation.release();

        assertEquals(0, cooldowns.remainingMs(PLAYER, "standing", WINDOW_MS));
    }

    @Test
    void releasingAnOldUseLeavesANewerOneInPlace() {
        CooldownReservation first = cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS);
        assertNotNull(first);
        first.release();
        assertNotNull(cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS));

        first.release();

        assertEquals(WINDOW_MS, cooldowns.remainingMs(PLAYER, "standing", WINDOW_MS));
    }

    @Test
    void aFullStoreDropsEndedUsesBeforeRunningOnes() {
        PlayerCooldowns small = new PlayerCooldowns(now::get, 2);
        small.tryAcquire(PLAYER, "standing", WINDOW_MS);
        small.tryAcquire(OTHER_PLAYER, "standing", 1_000);
        now.addAndGet(1_000);

        small.tryAcquire(THIRD_PLAYER, "standing", WINDOW_MS);

        assertEquals(WINDOW_MS - 1_000, small.remainingMs(PLAYER, "standing", WINDOW_MS));
        assertEquals(0, small.remainingMs(OTHER_PLAYER, "standing", WINDOW_MS));
        assertEquals(WINDOW_MS, small.remainingMs(THIRD_PLAYER, "standing", WINDOW_MS));
    }

    @Test
    void aStoreFullOfRunningUsesDropsTheOldest() {
        PlayerCooldowns small = new PlayerCooldowns(now::get, 2);
        small.tryAcquire(PLAYER, "standing", WINDOW_MS);
        small.tryAcquire(OTHER_PLAYER, "standing", WINDOW_MS);

        small.tryAcquire(THIRD_PLAYER, "standing", WINDOW_MS);

        assertEquals(0, small.remainingMs(PLAYER, "standing", WINDOW_MS));
        assertEquals(WINDOW_MS, small.remainingMs(OTHER_PLAYER, "standing", WINDOW_MS));
        assertEquals(WINDOW_MS, small.remainingMs(THIRD_PLAYER, "standing", WINDOW_MS));
    }

    @Test
    void oneOfManyThreadsGetsTheUse() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> attempts = new ArrayList<>();
            for (int thread = 0; thread < threads; thread++) {
                Callable<Boolean> attempt = () -> {
                    start.await();
                    return cooldowns.tryAcquire(PLAYER, "standing", WINDOW_MS) != null;
                };
                attempts.add(pool.submit(attempt));
            }
            start.countDown();

            int granted = 0;
            for (Future<Boolean> attempt : attempts) if (attempt.get(10, TimeUnit.SECONDS)) granted++;
            assertEquals(1, granted);
        } finally {
            pool.shutdownNow();
        }
    }
}
