package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.usage.AiCircuitBreaker;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class CapabilityLane {
    private final AiCircuitBreaker breaker = new AiCircuitBreaker();
    private final AdaptiveConcurrency concurrency = new AdaptiveConcurrency();
    private volatile Outcome lastSuccess = Outcome.NONE;
    private volatile Outcome lastFailure = Outcome.NONE;

    public Admission admit(int configuredConcurrency, Instant now) {
        Optional<AiCircuitBreaker.Pass> pass = breaker.admit(now);
        if (pass.isEmpty()) {
            return Admission.refused(AiFailureKind.BUSY, true);
        }
        Optional<AdaptiveConcurrency.Permit> permit = concurrency.tryAcquire(configuredConcurrency);
        if (permit.isEmpty()) {
            breaker.release(pass.get());
            return Admission.refused(AiFailureKind.BUSY, false);
        }
        return new Admission(new Pass(pass.get(), permit.get(), configuredConcurrency), null, false);
    }

    public LaneView view(int configuredConcurrency, Instant now) {
        return new LaneView(lastSuccess.at(), lastFailure.kind(), lastFailure.at(), breaker.pausedUntil(now),
            concurrency.limit(configuredConcurrency));
    }

    public void reset() {
        breaker.reset();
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
        private final int configuredConcurrency;

        private Pass(AiCircuitBreaker.Pass breakerPass, AdaptiveConcurrency.Permit permit, int configuredConcurrency) {
            this.breakerPass = breakerPass;
            this.permit = permit;
            this.configuredConcurrency = configuredConcurrency;
        }

        public void succeeded(Instant now) {
            lastSuccess = new Outcome(null, now);
            breaker.recordSuccess();
            concurrency.recover(configuredConcurrency);
        }

        public boolean failed(AiFailureKind kind, Instant now) {
            lastFailure = new Outcome(kind, now);
            if (kind == AiFailureKind.RATE_LIMITED) {
                concurrency.backOff(configuredConcurrency);
                return false;
            }
            return breaker.recordFailure(kind, now);
        }

        @Override
        public void close() {
            permit.close();
            breaker.release(breakerPass);
        }
    }
}
