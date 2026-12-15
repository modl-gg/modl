package gg.modl.minecraft.core.embedded;

import gg.modl.update.AttemptClock;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupProgressTest {
    private final AtomicLong now = new AtomicLong();
    private final StartupProgress progress = new StartupProgress(now::get);

    @Test
    void aReportWidensTheWindowToItsBudget() {
        progress.report(900);

        assertEquals(900, window());
    }

    @Test
    void aReportNeverShortensTheDefaultWindow() {
        progress.report(5);

        assertEquals(AttemptClock.EMBEDDED_IDLE_SECONDS, window());
    }

    @Test
    void aReportCountsAsProgress() {
        long start = progress.nowNanos();
        now.addAndGet(TimeUnit.SECONDS.toNanos(170));

        progress.report(0);

        assertEquals(0, progress.since(start).idleSeconds());
    }

    @Test
    void theWindowIsTheSharedAttemptPolicy() {
        long start = progress.nowNanos();
        progress.report(600);

        now.addAndGet(TimeUnit.SECONDS.toNanos(599));
        assertFalse(progress.since(start).stalled());
        now.addAndGet(TimeUnit.SECONDS.toNanos(1));
        assertTrue(progress.since(start).stalled());
        assertEquals(AttemptClock.EMBEDDED.windowSeconds(600), progress.since(start).windowSeconds());
    }

    @Test
    void aNewStartReturnsToTheDefaultWindowAndForgetsTheUpdate() {
        progress.attemptingUpdate();
        progress.waitingForPreviousStart(true);
        progress.report(900);

        progress.beginStart();
        long start = progress.nowNanos();
        now.addAndGet(TimeUnit.SECONDS.toNanos(AttemptClock.EMBEDDED_IDLE_SECONDS));

        StartupProgress.Reading reading = progress.since(start);
        assertEquals(AttemptClock.EMBEDDED_IDLE_SECONDS, window());
        assertFalse(reading.updating());
        assertTrue(reading.stalled());
    }

    @Test
    void waitingForThePreviousStartIsNeverAStall() {
        long start = progress.nowNanos();
        progress.waitingForPreviousStart(true);
        now.addAndGet(TimeUnit.SECONDS.toNanos(AttemptClock.EMBEDDED_IDLE_SECONDS * 10));

        assertFalse(progress.since(start).stalled());
        progress.waitingForPreviousStart(false);
        now.addAndGet(TimeUnit.SECONDS.toNanos(AttemptClock.EMBEDDED_IDLE_SECONDS));
        assertTrue(progress.since(start).stalled());
    }

    @Test
    void progressIsForwardedToTheHolderOfTheServerLock() {
        AtomicInteger forwarded = new AtomicInteger();
        progress.forwardTo(forwarded::incrementAndGet);

        progress.advance();
        progress.report(10);

        assertEquals(2, forwarded.get());
        assertTrue(window() >= AttemptClock.EMBEDDED_IDLE_SECONDS);
    }

    private long window() {
        return progress.since(progress.nowNanos()).windowSeconds();
    }
}
