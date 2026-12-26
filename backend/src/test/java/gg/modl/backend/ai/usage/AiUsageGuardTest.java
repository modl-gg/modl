package gg.modl.backend.ai.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.ai.capability.AiCircuitBreaker;
import gg.modl.backend.ai.capability.UsageLedger;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.support.MutableClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class AiUsageGuardTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String REPORTER = "11111111-2222-3333-4444-555555555555";
    private static final String REPORT = "CHAT-100001";
    private static final AiUsageLimits ONE_AT_A_TIME = new AiUsageLimits(60, 500, 5, 1, 4096);

    @Test
    void aBusyRefusalLeavesTheReportersBudgetUntouched() {
        AiReporterLimiter reporters = new AiReporterLimiter();
        AiRuntimeState runtime = new AiRuntimeState(mock(UsageLedger.class), Clock.fixed(NOW, ZoneOffset.UTC), Duration.ZERO);
        AiUsageGuard guard = new AiUsageGuard(runtime, reporters, Clock.fixed(NOW, ZoneOffset.UTC));
        AiUsageGuard.Admitted held = guard.admit("other", "other-report", ONE_AT_A_TIME).admitted().orElseThrow();
        int perHour = ONE_AT_A_TIME.reportsPerReporterPerHour();

        for (int attempt = 0; attempt < perHour; attempt++) {
            assertThat(guard.admit(REPORTER, "report-" + attempt, ONE_AT_A_TIME).refusal()).isEqualTo(AiFailureKind.BUSY);
        }

        held.close();
        assertThat(reporters.tryAcquire(REPORTER, REPORT, perHour, NOW)).isTrue();
    }

    @Test
    void aReporterOverTheLimitReleasesTheSlot() {
        AiRuntimeState runtime = new AiRuntimeState(mock(UsageLedger.class), Clock.fixed(NOW, ZoneOffset.UTC), Duration.ZERO);
        AiUsageGuard guard = new AiUsageGuard(runtime, new AiReporterLimiter(), Clock.fixed(NOW, ZoneOffset.UTC));
        AiUsageLimits onePerReporter = new AiUsageLimits(60, 500, 1, 1, 4096);
        guard.admit(REPORTER, REPORT, onePerReporter).admitted().orElseThrow().close();

        assertThat(guard.admit(REPORTER, "second-report", onePerReporter).refusal()).isEqualTo(AiFailureKind.REPORTER_LIMIT);
        assertThat(guard.admit("other", "other-report", onePerReporter).admitted()).isPresent();
    }

    @Test
    void closingAnAdmissionWithoutAnOutcomeHandsTheProbeToTheNextCall() {
        MutableClock clock = new MutableClock(NOW);
        AiRuntimeState runtime = new AiRuntimeState(mock(UsageLedger.class), clock, Duration.ZERO);
        AiUsageGuard guard = new AiUsageGuard(runtime, new AiReporterLimiter(), clock);
        runtime.recordFailure(AiFailureKind.AUTH);
        clock.advance(AiCircuitBreaker.HARD_PAUSE.plusSeconds(1));
        AiUsageGuard.Admitted probe = guard.admit(REPORTER, REPORT, AiUsageLimits.DEFAULTS).admitted().orElseThrow();
        assertThat(guard.admit(REPORTER, REPORT, AiUsageLimits.DEFAULTS).admitted()).isEmpty();

        probe.close();

        assertThat(guard.admit(REPORTER, REPORT, AiUsageLimits.DEFAULTS).admitted()).isPresent();
    }

    @Test
    void aRefusedProbeIsReleased() {
        MutableClock clock = new MutableClock(NOW);
        AiRuntimeState runtime = new AiRuntimeState(mock(UsageLedger.class), clock, Duration.ZERO);
        AiUsageGuard guard = new AiUsageGuard(runtime, new AiReporterLimiter(), clock);
        AiUsageGuard.Admitted held = guard.admit("other", "other-report", ONE_AT_A_TIME).admitted().orElseThrow();
        runtime.recordFailure(AiFailureKind.AUTH);
        clock.advance(AiCircuitBreaker.HARD_PAUSE.plusSeconds(1));

        assertThat(guard.admit(REPORTER, REPORT, ONE_AT_A_TIME).refusal()).isEqualTo(AiFailureKind.BUSY);

        held.close();
        assertThat(guard.admit(REPORTER, REPORT, ONE_AT_A_TIME).admitted()).isPresent();
    }
}
