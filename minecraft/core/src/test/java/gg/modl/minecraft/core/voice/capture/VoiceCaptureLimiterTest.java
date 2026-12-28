package gg.modl.minecraft.core.voice.capture;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceCaptureLimiterTest {
    private final AtomicLong clock = new AtomicLong(1_000_000L);
    private final VoiceCaptureLimiter limiter = new VoiceCaptureLimiter(clock::get);

    @Test
    void aReporterCapturesFiveTimesAnHour() {
        UUID reporter = UUID.randomUUID();
        for (int index = 0; index < VoiceCaptureLimiter.CAPTURES_PER_HOUR; index++) {
            assertTrue(limiter.tryAcquire(reporter));
            clock.addAndGet(1_000L);
        }

        assertFalse(limiter.available(reporter));
        assertFalse(limiter.tryAcquire(reporter));
        assertTrue(limiter.available(UUID.randomUUID()));
        assertTrue(limiter.tryAcquire(UUID.randomUUID()));
    }

    @Test
    void aCaptureGivenBackCanBeUsedAgain() {
        UUID reporter = UUID.randomUUID();
        for (int index = 0; index < VoiceCaptureLimiter.CAPTURES_PER_HOUR; index++) limiter.tryAcquire(reporter);

        limiter.giveBack(reporter);
        limiter.giveBack(UUID.randomUUID());

        assertTrue(limiter.tryAcquire(reporter));
        assertFalse(limiter.available(reporter));
    }

    @Test
    void theOldestCaptureLeavesTheHourAndFreesASlot() {
        UUID reporter = UUID.randomUUID();
        for (int index = 0; index < VoiceCaptureLimiter.CAPTURES_PER_HOUR; index++) limiter.tryAcquire(reporter);

        clock.addAndGet(VoiceCaptureLimiter.WINDOW_MILLIS);

        assertTrue(limiter.available(reporter));
        assertTrue(limiter.tryAcquire(reporter));
    }
}
