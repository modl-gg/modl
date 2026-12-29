package gg.modl.minecraft.core.embedded;

import gg.modl.update.state.AttemptClock;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupProgressTest {
    private final AtomicLong now = new AtomicLong();
    private final StartupProgress progress = new StartupProgress(now::get, () -> { });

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
        now.addAndGet(TimeUnit.SECONDS.toNanos(170));

        assertFalse(progress.since(start).stalled());
    }

    @Test
    void onlyHostStepsRestartThePanelStartTime() {
        long start = progress.nowNanos();
        now.addAndGet(TimeUnit.SECONDS.toNanos(170));

        progress.report(0);
        assertEquals(170, progress.since(start).panelStartSeconds());

        progress.advance();
        assertEquals(0, progress.since(start).panelStartSeconds());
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
    void aNewStartReturnsToTheDefaultWindow() {
        progress.waitingForPreviousStart(true);
        progress.report(900);

        progress.beginStart();
        long start = progress.nowNanos();
        now.addAndGet(TimeUnit.SECONDS.toNanos(AttemptClock.EMBEDDED_IDLE_SECONDS));

        StartupProgress.Reading reading = progress.since(start);
        assertEquals(AttemptClock.EMBEDDED_IDLE_SECONDS, window());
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
    void everyProgressIsPassedOn() {
        AtomicInteger forwarded = new AtomicInteger();
        StartupProgress passingOn = new StartupProgress(now::get, forwarded::incrementAndGet);

        passingOn.advance();
        passingOn.report(10);
        passingOn.waitingForPreviousStart(true);

        assertEquals(3, forwarded.get());
    }

    private long window() {
        return progress.since(progress.nowNanos()).windowSeconds();
    }
}
