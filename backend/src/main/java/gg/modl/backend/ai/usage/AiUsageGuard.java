package gg.modl.backend.ai.usage;

import gg.modl.backend.ai.capability.UsageGuard;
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
    private final Clock clock;

    public Admission admit(@Nullable String reporterUuid, String ticketId, AiUsageLimits limits) {
        UsageGuard.Admission admission = runtime.admit(limits);
        Optional<UsageGuard.Admitted> admitted = admission.granted();
        if (admitted.isEmpty()) {
            return admission.paused() ? Admission.paused() : Admission.refused(AiFailureKind.BUSY);
        }
        if (!reporterLimiter.tryAcquire(reporterUuid, ticketId, limits.reportsPerReporterPerHour(), clock.instant())) {
            admitted.get().close();
            return Admission.refused(AiFailureKind.REPORTER_LIMIT);
        }
        return Admission.admitted(new Admitted(admitted.get()));
    }

    public AiAttemptGate meteredSends(AiUsageLimits limits) {
        return () -> runtime.meter(limits);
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

    public static final class Admitted implements AutoCloseable {
        private final UsageGuard.Admitted admitted;

        private Admitted(UsageGuard.Admitted admitted) {
            this.admitted = admitted;
        }

        @Override
        public void close() {
            admitted.close();
        }
    }
}
