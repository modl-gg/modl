package gg.modl.backend.support;

import java.time.Duration;

@FunctionalInterface
interface RateLimitWait {
    void pass(Duration retryAfter) throws InterruptedException;
}
