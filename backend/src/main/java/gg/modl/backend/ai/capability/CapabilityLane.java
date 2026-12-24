package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.usage.AiCircuitBreaker;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class CapabilityLane {
    private final AiCircuitBreaker breaker = new AiCircuitBreaker();
    private final AdaptiveConcurrency concurrency = new AdaptiveConcurrency();
    private volatile int configuredConcurrency = 1;
    private volatile Outcome lastSuccess = Outcome.NONE;
    private volatile Outcome lastFailure = Outcome.NONE;

    public Admission admit(int configuredConcurrency, Instant now) {
        return admit(configuredConcurrency, Duration.ZERO, () -> now);
    }

    public Admission admit(int configured, Duration queueWait, InstantSource time) {
        configuredConcurrency = configured;
        if (breaker.refuses(time.instant())) {
            return Admission.refused(AiFailureKind.BUSY, true);
        }
        Optional<AdaptiveConcurrency.Permit> permit = concurrency.acquire(configured, queueWait);
        if (permit.isEmpty()) {
            return Admission.refused(AiFailureKind.BUSY, false);
        }
        Optional<AiCircuitBreaker.Pass> pass = breaker.admit(time.instant());
        if (pass.isEmpty()) {
            permit.get().close();
            return Admission.refused(AiFailureKind.BUSY, true);
        }
        return new Admission(new Pass(pass.get(), permit.get()), null, false);
    }

    public void succeeded(Instant now) {
        lastSuccess = new Outcome(null, now);
        breaker.recordSuccess();
        concurrency.recover(configuredConcurrency);
    }

    public boolean failed(AiFailureKind kind, Instant now) {
        lastFailure = new Outcome(kind, now);
        if (kind == AiFailureKind.RATE_LIMITED && canBackOff()) {
            concurrency.backOff(configuredConcurrency);
            return false;
        }
        return breaker.recordFailure(kind, now);
    }

    private boolean canBackOff() {
        return concurrency.limit(configuredConcurrency) > 1 && !breaker.probing();
    }

    public LaneView view(int configured, Instant now) {
        return new LaneView(lastSuccess.at(), lastFailure.kind(), lastFailure.at(), breaker.pausedUntil(now), concurrency.limit(configured));
    }

    int waiting() {
        return concurrency.waiting();
    }

    public void reset() {
        breaker.reset();
        concurrency.reset();
        lastFailure = Outcome.NONE;
    }

    public record Admission(@Nullable Pass pass, @Nullable AiFailureKind refusal, boolean paused) {
        static Admission refused(AiFailureKind kind, boolean paused) {
            return new Admission(null, kind, paused);
        }

        public Optional<Pass> admitted() {
            return Optional.ofNullable(pass);
        }
    }

    public record LaneView(@Nullable Instant lastSuccessAt, @Nullable AiFailureKind lastFailure, @Nullable Instant lastFailureAt,
                           @Nullable Instant pausedUntil, int concurrencyLimit) {
    }

    private record Outcome(@Nullable AiFailureKind kind, @Nullable Instant at) {
        static final Outcome NONE = new Outcome(null, null);
    }

    public final class Pass implements AutoCloseable {
        private final AiCircuitBreaker.Pass breakerPass;
        private final AdaptiveConcurrency.Permit permit;

        private Pass(AiCircuitBreaker.Pass breakerPass, AdaptiveConcurrency.Permit permit) {
            this.breakerPass = breakerPass;
            this.permit = permit;
        }

        public void succeeded(Instant now) {
            CapabilityLane.this.succeeded(now);
        }

        public boolean failed(AiFailureKind kind, Instant now) {
            return CapabilityLane.this.failed(kind, now);
        }

        @Override
        public void close() {
            permit.close();
            breaker.release(breakerPass);
        }
    }
}
