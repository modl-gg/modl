package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.HttpErrorMapping;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig.RateLimitTier;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketNoteRateLimit {
    private final RateLimitConfig rateLimits;

    public void takeOne(String staffEmail, String clientNetwork) {
        rateLimits.accountBucket(RateLimitTier.PANEL_HEAVY, staffEmail, clientNetwork).ifPresent(bucket -> {
            ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
            if (!probe.isConsumed()) {
                throw new TooManyRequestsException("Too many notes; try again shortly",
                    HttpErrorMapping.machineCode(HttpStatus.TOO_MANY_REQUESTS), Duration.ofNanos(probe.getNanosToWaitForRefill()).plusSeconds(1));
            }
        });
    }
}
