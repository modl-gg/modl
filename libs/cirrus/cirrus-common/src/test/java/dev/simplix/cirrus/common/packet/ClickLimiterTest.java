package dev.simplix.cirrus.common.packet;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClickLimiterTest {

    private final AtomicLong now = new AtomicLong(5_000);
    private final ClickLimiter limiter = new ClickLimiter(now::get);

    @Test
    void aFloodOfClicksStopsUntilTheNextWindowWithoutAffectingOthers() {
        UUID flooding = UUID.randomUUID();
        for (int click = 0; click < ClickLimiter.CLICKS_PER_WINDOW; click++) {
            assertTrue(limiter.allows(flooding));
        }

        assertFalse(limiter.allows(flooding));
        assertTrue(limiter.allows(UUID.randomUUID()));

        now.addAndGet(ClickLimiter.WINDOW_MS);
        assertTrue(limiter.allows(flooding));
    }
}
