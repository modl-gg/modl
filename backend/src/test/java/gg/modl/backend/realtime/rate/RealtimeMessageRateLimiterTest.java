package gg.modl.backend.realtime.rate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.state.RealtimeOutbox;
import gg.modl.backend.support.MutableClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class RealtimeMessageRateLimiterTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));

    @Test
    void springCanCreateRateLimiterBeanWithRealtimePropertiesAndClockDependencies() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(RealtimeProperties.class);
            context.registerBean(Clock.class, () -> clock);
            context.register(RealtimeMessageRateLimiter.class);

            assertDoesNotThrow(context::refresh);

            assertNotNull(context.getBean(RealtimeMessageRateLimiter.class));
        }
    }

    @Test
    void rejectsMessagesAfterConnectionExceedsWindowLimit() {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setInboundRateLimitMessages(2);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeMessageRateLimiter limiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeConnectionState state = new RealtimeConnectionState(new RealtimeOutbox(16, 65_536), clock);

        assertTrue(limiter.tryAcquire(state));
        assertTrue(limiter.tryAcquire(state));
        assertFalse(limiter.tryAcquire(state));
    }

    @Test
    void theWindowOpensAgainOnceItsLengthHasPassedOnTheClock() {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeMessageRateLimiter limiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeConnectionState state = new RealtimeConnectionState(new RealtimeOutbox(16, 65_536), clock);

        assertTrue(limiter.tryAcquire(state));
        clock.advance(Duration.ofSeconds(59));
        assertFalse(limiter.tryAcquire(state));
        clock.advance(Duration.ofSeconds(1));
        assertTrue(limiter.tryAcquire(state));
    }
}
