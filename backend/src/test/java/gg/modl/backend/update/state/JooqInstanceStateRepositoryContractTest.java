package gg.modl.backend.update.state;

import static gg.modl.backend.database.jooq.Tables.INSTANCE_STATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.failure.ValueTooLongException;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.io.TempDir;

class JooqInstanceStateRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String ENVELOPE = "{\"release\":\"" + "x".repeat(70_000) + "\"}";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aFreshInstallationHasNoRolloutAndNoAutomaticPatches(DialectTarget target) {
        with(target, (database, repository) -> {
            InstanceState state = state(database, repository);

            assertThat(state.rollout()).isNull();
            assertThat(state.serverUpdateAttempt()).isZero();
            assertThat(state.automaticPatches()).isFalse();
        });
    }

    @SqlContractTest
    void aRolloutMovesOnceAndEndsOnce(DialectTarget target) {
        with(target, (database, repository) -> {
            database.unitOfWork().write(() -> repository.startRollout("3.1.0", ENVELOPE, NOW));
            assertThat(state(database, repository).rollout()).isEqualTo(new StoredRollout("3.1.0", ENVELOPE, NOW, false, false));
            assertThat(state(database, repository).serverUpdateAttempt()).isEqualTo(NOW.toEpochMilli());

            assertThat(database.unitOfWork().write(() -> repository.moveRolloutToRestarting("3.1.0", NOW))).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.moveRolloutToRestarting("3.1.0", NOW))).isFalse();
            assertThat(state(database, repository).rollout()).isEqualTo(new StoredRollout("3.1.0", ENVELOPE, NOW, true, false));

            assertThat(database.unitOfWork().write(() -> repository.endRollout("3.1.0", NOW))).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.endRollout("3.1.0", NOW))).isFalse();
            assertThat(state(database, repository).rollout()).isNull();
            assertThat(state(database, repository).serverUpdateAttempt()).isEqualTo(NOW.toEpochMilli());
        });
    }

    @SqlContractTest
    void theOwnersContinueIsStoredOnceInBothPhasesAndEndsWithTheRollout(DialectTarget target) {
        with(target, (database, repository) -> {
            database.unitOfWork().write(() -> repository.startRollout("3.1.0", ENVELOPE, NOW));
            assertThat(database.unitOfWork().write(() -> repository.continueRollout("3.1.0", NOW))).isTrue();
            assertThat(database.unitOfWork().write(() -> repository.continueRollout("3.1.0", NOW))).isFalse();
            assertThat(state(database, repository).rollout()).isEqualTo(new StoredRollout("3.1.0", ENVELOPE, NOW, true, true));

            Instant later = NOW.plusSeconds(1);
            database.unitOfWork().write(() -> repository.startRollout("3.1.0", ENVELOPE, later));
            assertThat(state(database, repository).rollout()).isEqualTo(new StoredRollout("3.1.0", ENVELOPE, later, false, false));
            assertThat(database.unitOfWork().write(() -> repository.continueRollout("3.1.0", NOW))).isFalse();
            database.unitOfWork().write(() -> repository.moveRolloutToRestarting("3.1.0", later));
            assertThat(database.unitOfWork().write(() -> repository.continueRollout("3.1.0", later))).isTrue();

            database.unitOfWork().write(() -> repository.endRollout("3.1.0", later));
            assertThat(database.unitOfWork().read(() -> database.dsl().select(INSTANCE_STATE.ROLLOUT_CONTINUED).from(INSTANCE_STATE)
                .fetchSingle(INSTANCE_STATE.ROLLOUT_CONTINUED))).isFalse();
        });
    }

    @SqlContractTest
    void aReplacedRolloutIsNeverMovedOrEndedByItsPredecessor(DialectTarget target) {
        with(target, (database, repository) -> {
            Instant later = NOW.plusSeconds(1);
            database.unitOfWork().write(() -> repository.startRollout("3.1.0", ENVELOPE, NOW));
            database.unitOfWork().write(() -> repository.moveRolloutToRestarting("3.1.0", NOW));
            database.unitOfWork().write(() -> repository.startRollout("3.1.0", ENVELOPE, later));

            assertThat(state(database, repository).rollout()).isEqualTo(new StoredRollout("3.1.0", ENVELOPE, later, false, false));
            assertThat(state(database, repository).serverUpdateAttempt()).isEqualTo(later.toEpochMilli());
            assertThat(database.unitOfWork().write(() -> repository.moveRolloutToRestarting("3.1.0", NOW))).isFalse();
            assertThat(database.unitOfWork().write(() -> repository.endRollout("3.1.0", NOW))).isFalse();
            assertThat(database.unitOfWork().write(() -> repository.endRollout("3.2.0", later))).isFalse();
            assertThat(state(database, repository).rollout()).isNotNull();
        });
    }

    @SqlContractTest
    void theAttemptIsRaisedWithoutARolloutAndTheSettingsAreStored(DialectTarget target) {
        with(target, (database, repository) -> {
            database.unitOfWork().write(() -> repository.raiseServerUpdateAttempt(NOW));
            database.unitOfWork().write(() -> repository.updateSettings(false, true, true));

            InstanceState state = state(database, repository);
            assertThat(state.serverUpdateAttempt()).isEqualTo(NOW.toEpochMilli());
            assertThat(state.checksEnabled()).isFalse();
            assertThat(state.includePrereleases()).isTrue();
            assertThat(state.automaticPatches()).isTrue();
        });
    }

    @SqlContractTest
    void theAttemptNeverRepeatsWhenTheClockStandsStillOrGoesBack(DialectTarget target) {
        with(target, (database, repository) -> {
            database.unitOfWork().write(() -> repository.raiseServerUpdateAttempt(NOW));
            database.unitOfWork().write(() -> repository.raiseServerUpdateAttempt(NOW));
            database.unitOfWork().write(() -> repository.startRollout("3.1.0", ENVELOPE, NOW.minusSeconds(60)));

            assertThat(state(database, repository).serverUpdateAttempt()).isEqualTo(NOW.toEpochMilli() + 2);
        });
    }

    @SqlContractTest
    void anOverLongVersionIsRefused(DialectTarget target) {
        with(target, (database, repository) -> assertThatThrownBy(() -> database.unitOfWork()
            .write(() -> repository.startRollout("3".repeat(65), ENVELOPE, NOW))).isInstanceOf(ValueTooLongException.class));
    }

    private void with(DialectTarget target, BiConsumer<SqlTestDatabase, JooqInstanceStateRepository> test) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            database.unitOfWork().write(() -> database.dsl().insertInto(INSTANCE_STATE)
                .set(INSTANCE_STATE.ID, 1)
                .set(INSTANCE_STATE.LAST_RUN_VERSION, "3.0.0")
                .set(INSTANCE_STATE.VERSION_CHANGED_AT, NOW)
                .set(INSTANCE_STATE.CHECKS_ENABLED, true)
                .set(INSTANCE_STATE.INCLUDE_PRERELEASES, false)
                .set(INSTANCE_STATE.CHECK_FAILURES, 0)
                .execute());
            test.accept(database, new JooqInstanceStateRepository(database.dsl()));
        }
    }

    private static InstanceState state(SqlTestDatabase database, JooqInstanceStateRepository repository) {
        return database.unitOfWork().read(repository::find).orElseThrow();
    }
}
