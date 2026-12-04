package gg.modl.backend.ai.usage;

import gg.modl.backend.ai.model.AiAttemptGate;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiUsageLimits;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AiUsageGuard {
    private final AiRuntimeState runtime;
    private final AiReporterLimiter reporterLimiter;
    private final AiConcurrencyLimiter concurrencyLimiter;
    private final AiBudgetLedger ledger;
    private final Clock clock;

    public Admission admit(@Nullable String reporterUuid, AiUsageLimits limits) {
        Optional<AiCircuitBreaker.Pass> pass = runtime.admitCall();
        if (pass.isEmpty()) {
            return Admission.paused();
        }
        Optional<AiConcurrencyLimiter.Permit> permit = concurrencyLimiter.acquire(limits.concurrentCalls());
        if (permit.isEmpty()) {
            runtime.release(pass.get());
            return Admission.refused(AiFailureKind.BUSY);
        }
        Admitted admitted = new Admitted(permit.get(), pass.get());
        if (!reporterLimiter.tryAcquire(reporterUuid, limits.reportsPerReporterPerHour(), clock.instant())) {
            admitted.close();
            return Admission.refused(AiFailureKind.REPORTER_LIMIT);
        }
        return Admission.admitted(admitted);
    }

    public AiAttemptGate meteredSends(AiUsageLimits limits) {
        return () -> ledger.tryConsume(limits, clock.instant());
    }

    public record Admission(Optional<Admitted> admitted, @Nullable AiFailureKind refusal) {
        static Admission paused() {
            return new Admission(Optional.empty(), null);
        }

        static Admission refused(AiFailureKind kind) {
            return new Admission(Optional.empty(), kind);
        }

        static Admission admitted(Admitted admitted) {
            return new Admission(Optional.of(admitted), null);
        }
    }

    public final class Admitted implements AutoCloseable {
        private final AiConcurrencyLimiter.Permit permit;
        private final AiCircuitBreaker.Pass pass;

        private Admitted(AiConcurrencyLimiter.Permit permit, AiCircuitBreaker.Pass pass) {
            this.permit = permit;
            this.pass = pass;
        }

        @Override
        public void close() {
            permit.close();
            runtime.release(pass);
        }
    }
}
