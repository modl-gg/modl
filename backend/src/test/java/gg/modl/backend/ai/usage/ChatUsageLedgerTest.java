package gg.modl.backend.ai.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;

import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.instance.ParallelCalls;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.io.TempDir;

class ChatUsageLedgerTest {
    private static final Instant NOON = Instant.parse("2026-11-22T12:10:00Z");
    private static final AiUsageLimits TWO_PER_HOUR = new AiUsageLimits(2, 3, 5, 2, 4096);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void callsAreCountedUntilTheHourlyLimit(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            MutableClock clock = new MutableClock(NOON);
            AiRuntimeState runtime = new AiRuntimeState(kit.documents(), kit.unitOfWork(), clock);

            assertThat(runtime.meter(TWO_PER_HOUR)).isEmpty();
            clock.advance(Duration.ofMinutes(1));
            assertThat(runtime.acceptsWork(TWO_PER_HOUR)).isTrue();
            assertThat(runtime.meter(TWO_PER_HOUR)).isEmpty();
            assertThat(runtime.acceptsWork(TWO_PER_HOUR)).isFalse();
            clock.advance(Duration.ofMinutes(1));
            assertThat(runtime.meter(TWO_PER_HOUR)).contains(AiFailureKind.HOURLY_BUDGET);
            assertThat(runtime.view().callsThisHour()).isEqualTo(2);
        }
    }

    @SqlContractTest
    void windowsRollOnFixedUtcBoundariesAndTheDayLimitHolds(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            MutableClock clock = new MutableClock(NOON);
            AiRuntimeState runtime = new AiRuntimeState(kit.documents(), kit.unitOfWork(), clock);
            runtime.meter(TWO_PER_HOUR);
            runtime.meter(TWO_PER_HOUR);

            clock.advance(Duration.ofMinutes(50));
            assertThat(runtime.meter(TWO_PER_HOUR)).isEmpty();
            assertThat(runtime.meter(TWO_PER_HOUR)).contains(AiFailureKind.DAILY_BUDGET);
            clock.advance(Duration.ofHours(11));
            assertThat(runtime.meter(TWO_PER_HOUR)).isEmpty();
            assertThat(runtime.view().callsToday()).isEqualTo(1);
        }
    }

    @SqlContractTest
    void theCountSurvivesARestart(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            new AiRuntimeState(kit.documents(), kit.unitOfWork(), new MutableClock(NOON)).meter(TWO_PER_HOUR);

            AiRuntimeState restarted = new AiRuntimeState(kit.documents(), kit.unitOfWork(), new MutableClock(NOON.plusSeconds(300)));

            assertThat(restarted.view().callsThisHour()).isEqualTo(1);
        }
    }

    @SqlContractTest
    void countsInTheEarlierFormatAreKept(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            long hour = NOON.getEpochSecond() / 3600;
            long day = NOON.getEpochSecond() / 86_400;
            kit.store(SettingsType.AI_USAGE.id(), Map.of("hour", hour, "hourCalls", 2, "day", day, "dayCalls", 3));
            AiRuntimeState runtime = new AiRuntimeState(kit.documents(), kit.unitOfWork(), new MutableClock(NOON));

            assertThat(runtime.view().callsThisHour()).isEqualTo(2);
            assertThat(runtime.view().callsToday()).isEqualTo(3);
            assertThat(runtime.meter(TWO_PER_HOUR)).contains(AiFailureKind.DAILY_BUDGET);
        }
    }

    @SqlContractTest
    void concurrentCallersNeverExceedTheLimit(DialectTarget target) throws Exception {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            AiRuntimeState runtime = new AiRuntimeState(kit.documents(), kit.unitOfWork(), new MutableClock(NOON));
            AiUsageLimits fivePerHour = new AiUsageLimits(5, 100, 5, 2, 4096);

            List<ParallelCalls.Outcome<Optional<AiFailureKind>>> outcomes = ParallelCalls.run(8, index -> runtime.meter(fivePerHour));

            assertThat(outcomes).allMatch(ParallelCalls.Outcome::succeeded);
            assertThat(outcomes.stream().filter(outcome -> outcome.value().isEmpty())).hasSize(5);
            assertThat(runtime.view().callsThisHour()).isEqualTo(5);
        }
    }

    @SqlContractTest
    void aDatabaseFailureFailsClosed(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory)) {
            SettingsDocumentService documents = spy(kit.documents());
            doThrow(new DatabaseBusyException("busy", Duration.ofSeconds(1))).when(documents).updateFrom(any(), any(), any());
            AiRuntimeState runtime = new AiRuntimeState(documents, kit.unitOfWork(), new MutableClock(NOON));

            assertThatThrownBy(() -> runtime.meter(TWO_PER_HOUR)).isInstanceOf(DatabaseBusyException.class);
            assertThat(runtime.view().callsThisHour()).isZero();
        }
    }
}
