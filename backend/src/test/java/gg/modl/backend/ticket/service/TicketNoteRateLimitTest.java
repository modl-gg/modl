package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig.RateLimitTier;
import org.junit.jupiter.api.Test;

class TicketNoteRateLimitTest {
    private static final String CLIENT = "203.0.113.7";
    private static final String HELPER = "helper@example.com";

    private final RateLimitConfig rateLimits = new RateLimitConfig(new BucketPool());
    private final TicketNoteRateLimit noteRateLimit = new TicketNoteRateLimit(rateLimits);

    @Test
    void notesOfATicketUpdateUseTheBudgetOfTheNotesEndpoint() {
        rateLimits.accountBucket(RateLimitTier.PANEL_HEAVY, HELPER, CLIENT).orElseThrow()
            .tryConsume(RateLimitTier.PANEL_HEAVY.getCapacity() - 1);

        noteRateLimit.takeOne(HELPER, CLIENT);

        assertThatThrownBy(() -> noteRateLimit.takeOne(HELPER, CLIENT)).isInstanceOf(TooManyRequestsException.class);
        noteRateLimit.takeOne("mod@example.com", CLIENT);
        assertThat(rateLimits.accountBucket(RateLimitTier.PANEL_HEAVY, HELPER, CLIENT).orElseThrow().tryConsume(1)).isFalse();
    }
}
