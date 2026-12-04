package gg.modl.backend.ai.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.support.MutableClock;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AiUsageGuardTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String REPORTER = "11111111-2222-3333-4444-555555555555";

    @Test
    void aBusyRefusalLeavesTheReportersBudgetUntouched() {
        AiReporterLimiter reporters = new AiReporterLimiter();
        AiConcurrencyLimiter busy = mock(AiConcurrencyLimiter.class);
        when(busy.acquire(anyInt())).thenReturn(Optional.empty());
        AiRuntimeState runtime = mock(AiRuntimeState.class);
        when(runtime.admitCall()).thenReturn(Optional.of(AiCircuitBreaker.Pass.THROUGH));
        AiUsageGuard guard = new AiUsageGuard(runtime, reporters, busy, mock(AiBudgetLedger.class), Clock.fixed(NOW, ZoneOffset.UTC));
        int perHour = AiUsageLimits.DEFAULTS.reportsPerReporterPerHour();

        for (int attempt = 0; attempt < perHour; attempt++) {
            assertThat(guard.admit(REPORTER, AiUsageLimits.DEFAULTS).refusal()).isEqualTo(AiFailureKind.BUSY);
        }

        assertThat(reporters.tryAcquire(REPORTER, perHour, NOW)).isTrue();
    }

    @Test
    void closingAnAdmissionWithoutAnOutcomeHandsTheProbeToTheNextCall() {
        AiRuntimeState runtime = pausedRuntime();
        AiUsageGuard guard = new AiUsageGuard(runtime, new AiReporterLimiter(), new AiConcurrencyLimiter(),
            mock(AiBudgetLedger.class), Clock.fixed(NOW, ZoneOffset.UTC));
        AiUsageGuard.Admitted probe = guard.admit(REPORTER, AiUsageLimits.DEFAULTS).admitted().orElseThrow();
        assertThat(guard.admit(REPORTER, AiUsageLimits.DEFAULTS).admitted()).isEmpty();

        probe.close();

        assertThat(guard.admit(REPORTER, AiUsageLimits.DEFAULTS).admitted()).isPresent();
    }

    @Test
    void aRefusedProbeIsReleased() {
        AiRuntimeState runtime = pausedRuntime();
        AiConcurrencyLimiter busy = mock(AiConcurrencyLimiter.class);
        when(busy.acquire(anyInt())).thenReturn(Optional.empty());
        AiUsageGuard guard = new AiUsageGuard(runtime, new AiReporterLimiter(), busy, mock(AiBudgetLedger.class),
            Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(guard.admit(REPORTER, AiUsageLimits.DEFAULTS).refusal()).isEqualTo(AiFailureKind.BUSY);

        assertThat(runtime.admitCall()).isPresent();
    }

    private static AiRuntimeState pausedRuntime() {
        MutableClock clock = new MutableClock(NOW.minus(AiCircuitBreaker.HARD_PAUSE).minusSeconds(1));
        AiRuntimeState runtime = new AiRuntimeState(mock(AiBudgetLedger.class), clock);
        runtime.recordFailure(AiFailureKind.AUTH);
        clock.advance(AiCircuitBreaker.HARD_PAUSE.plusSeconds(1));
        return runtime;
    }
}
