package gg.modl.minecraft.core.embedded;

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

        assertEquals(900, progress.stallTimeoutSeconds());
    }

    @Test
    void aReportNeverShortensTheDefaultWindow() {
        progress.report(5);

        assertEquals(StartupProgress.STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());
    }

    @Test
    void aReportCountsAsProgress() {
        long start = progress.nowNanos();
        now.addAndGet(TimeUnit.SECONDS.toNanos(170));

        progress.report(0);

        assertEquals(0, progress.idleNanosSince(start));
    }

    @Test
    void aNewStartReturnsToTheDefaultWindowAndForgetsTheUpdate() {
        progress.attemptingUpdate();
        progress.waitingForPreviousStart(true);
        progress.report(900);

        progress.beginStart();

        assertEquals(StartupProgress.STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());
        assertFalse(progress.updating());
        assertFalse(progress.waitingForPreviousStart());
    }

    @Test
    void progressIsForwardedToTheHolderOfTheServerLock() {
        AtomicInteger forwarded = new AtomicInteger();
        progress.forwardTo(forwarded::incrementAndGet);

        progress.advance();
        progress.report(10);

        assertEquals(2, forwarded.get());
        assertTrue(progress.stallTimeoutSeconds() >= StartupProgress.STALL_TIMEOUT_SECONDS);
    }
}
