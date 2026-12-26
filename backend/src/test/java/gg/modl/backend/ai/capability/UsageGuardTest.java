package gg.modl.backend.ai.capability;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class UsageGuardTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T12:10:00Z"), ZoneOffset.UTC);
    private static final UsageBudget BUDGET = new UsageBudget(1, List.of(UsageCeiling.perHour(UsageMetric.AUDIO_SECONDS, 60),
        UsageCeiling.perDay(UsageMetric.AUDIO_SECONDS, 600)));

    private static final UsageBudget WIDE_BUDGET = new UsageBudget(1, List.of(UsageCeiling.perHour(UsageMetric.AUDIO_SECONDS, 3_600)));

    @TempDir
    Path dataDirectory;

    private enum Lane {
        REPORT,
        LIVE
    }

    @SqlContractTest
    void chargesSurviveARestartOfTheGuard(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            UsageGuard<Lane> first = guard(kit);
            first.admit(Lane.REPORT, BUDGET, new UsageUnit.AudioSeconds(45)).granted().orElseThrow().succeeded();

            UsageGuard<Lane> restarted = guard(kit);

            assertThat(restarted.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isEqualTo(45);
            UsageGuard.Admission refused = restarted.admit(Lane.REPORT, BUDGET, new UsageUnit.AudioSeconds(30));
            assertThat(refused.granted()).isEmpty();
            assertThat(refused.refusal()).isEqualTo(AiFailureKind.HOURLY_BUDGET);
            assertThat(restarted.admit(Lane.LIVE, BUDGET, new UsageUnit.AudioSeconds(30)).granted()).isPresent();
        }
    }

    @SqlContractTest
    void aFailedCallIsRefunded(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            UsageGuard<Lane> guard = guard(kit);
            try (UsageGuard.Admitted admitted = guard.admit(Lane.REPORT, BUDGET, new UsageUnit.AudioSeconds(50)).granted().orElseThrow()) {
                admitted.failed(AiFailureKind.PROVIDER_ERROR, new UsageUnit.AudioSeconds(30));
            }

            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isZero();
        }
    }

    @SqlContractTest
    void anAdmissionClosedWithoutAnOutcomeIsRefunded(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            UsageGuard<Lane> guard = guard(kit);
            try (UsageGuard.Admitted ignored = guard.admit(Lane.REPORT, BUDGET, new UsageUnit.AudioSeconds(50)).granted().orElseThrow()) {
                assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isEqualTo(50);
            }

            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isZero();
            assertThat(guard.admit(Lane.REPORT, BUDGET, new UsageUnit.AudioSeconds(50)).granted()).isPresent();
        }
    }

    @SqlContractTest
    void onlyTheUnspentPartOfAChargeIsRefunded(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            UsageGuard<Lane> guard = guard(kit);
            try (UsageGuard.Admitted admitted = guard.admit(Lane.REPORT, BUDGET, new UsageUnit.AudioSeconds(50)).granted().orElseThrow()) {
                admitted.spent(new UsageUnit.AudioSeconds(20));
                admitted.failed(AiFailureKind.PROVIDER_ERROR, new UsageUnit.AudioSeconds(30));
            }

            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isEqualTo(20);
        }
    }

    @SqlContractTest
    void anAnsweredFailureCostsThePartThatWasSent(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            UsageGuard<Lane> guard = guard(kit);
            long used = 0;
            for (AiFailureKind kind : EnumSet.of(AiFailureKind.INVALID_RESPONSE, AiFailureKind.TRUNCATED, AiFailureKind.REFUSED,
                AiFailureKind.FILTERED)) {
                try (UsageGuard.Admitted admitted = guard.admit(Lane.REPORT, WIDE_BUDGET, new UsageUnit.AudioSeconds(60)).granted().orElseThrow()) {
                    admitted.spent(new UsageUnit.AudioSeconds(20));
                    admitted.failed(kind, new UsageUnit.AudioSeconds(10));
                }
                used += 30;
                assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).as(kind.name()).isEqualTo(used);
            }

            try (UsageGuard.Admitted admitted = guard.admit(Lane.REPORT, WIDE_BUDGET, new UsageUnit.AudioSeconds(60)).granted().orElseThrow()) {
                admitted.spent(new UsageUnit.AudioSeconds(20));
                admitted.failed(AiFailureKind.TIMEOUT, new UsageUnit.AudioSeconds(10));
            }
            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isEqualTo(used + 20);
        }
    }

    @SqlContractTest
    void theRealUseReplacesTheEstimate(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            UsageGuard<Lane> guard = guard(kit);
            settle(guard, 50, 20);
            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isEqualTo(20);

            settle(guard, 30, 90);
            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isEqualTo(110);
        }
    }

    @SqlContractTest
    void theRealUseIsBookedWhereTheEstimateWas(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            MutableClock clock = new MutableClock(CLOCK.instant());
            UsageGuard<Lane> guard = guard(kit, clock);
            try (UsageGuard.Admitted admitted = guard.admit(Lane.REPORT, BUDGET, new UsageUnit.AudioSeconds(50)).granted().orElseThrow()) {
                clock.advance(Duration.ofHours(1));
                admitted.settle(new UsageUnit.AudioSeconds(80));
                admitted.succeeded();
            }

            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR)).isZero();
            assertThat(guard.used(Lane.REPORT, UsageMetric.AUDIO_SECONDS, UsageWindow.DAY)).isEqualTo(80);
        }
    }

    private static void settle(UsageGuard<Lane> guard, long estimate, long actual) {
        try (UsageGuard.Admitted admitted = guard.admit(Lane.REPORT, WIDE_BUDGET, new UsageUnit.AudioSeconds(estimate)).granted().orElseThrow()) {
            admitted.settle(new UsageUnit.AudioSeconds(actual));
        }
    }

    private static UsageGuard<Lane> guard(InstanceTestKit kit) {
        return guard(kit, CLOCK);
    }

    private static UsageGuard<Lane> guard(InstanceTestKit kit, Clock clock) {
        return new UsageGuard<>(Lane.class, new UsageLedger(UsageBudgetDocument.TRANSCRIPTION_USAGE, kit.documents(), kit.unitOfWork()), clock);
    }
}
