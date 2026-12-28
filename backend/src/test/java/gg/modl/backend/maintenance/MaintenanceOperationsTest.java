package gg.modl.backend.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ConflictException;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class MaintenanceOperationsTest {
    private static final Set<MaintenanceKind> OWNED_BY_THEIR_SERVICE =
        EnumSet.of(MaintenanceKind.STORAGE_MOVE, MaintenanceKind.PLUGIN_IMPORT, MaintenanceKind.HOSTED_IMPORT);

    @ParameterizedTest
    @EnumSource(MaintenanceKind.class)
    void everyPairConflictsExceptWhereTheServiceDecidesAndTheUpdateOfARollout(MaintenanceKind starting) {
        for (MaintenanceKind running : MaintenanceKind.values()) {
            Optional<MaintenanceConflict> conflict = MaintenanceConflicts.between(starting, running);
            boolean decidedByTheService = starting == running && OWNED_BY_THEIR_SERVICE.contains(starting);
            boolean partOfTheRollout = running == MaintenanceKind.SERVER_ROLLOUT
                && (starting == MaintenanceKind.UPDATE || starting == MaintenanceKind.SERVER_ROLLOUT);

            assertThat(conflict.isEmpty()).as(starting + " while " + running).isEqualTo(decidedByTheService || partOfTheRollout);
            conflict.ifPresent(found -> {
                assertThat(found.starting()).isEqualTo(starting);
                assertThat(found.running()).isEqualTo(running);
                assertThat(found.code()).isNotBlank();
                assertThat(found.message()).isNotBlank();
            });
        }
    }

    @Test
    void theCodesClientsBranchOnStayAsTheyWere() {
        Map<MaintenanceKind, Map<MaintenanceKind, String>> expected = Map.of(
            MaintenanceKind.UPDATE, Map.of(MaintenanceKind.UPDATE, "UPDATE_IN_PROGRESS",
                MaintenanceKind.DATABASE_MOVE, "UPDATE_DATABASE_MOVING", MaintenanceKind.STORAGE_MOVE, "UPDATE_STORAGE_MOVING",
                MaintenanceKind.PLUGIN_IMPORT, "UPDATE_IMPORT_RUNNING", MaintenanceKind.HOSTED_IMPORT, "UPDATE_IMPORT_RUNNING"),
            MaintenanceKind.DATABASE_MOVE, Map.of(MaintenanceKind.UPDATE, "DATABASE_UPDATE_INSTALLING",
                MaintenanceKind.DATABASE_MOVE, "DATABASE_MOVE_RUNNING", MaintenanceKind.STORAGE_MOVE, "DATABASE_STORAGE_MOVING",
                MaintenanceKind.PLUGIN_IMPORT, "DATABASE_IMPORT_RUNNING", MaintenanceKind.HOSTED_IMPORT, "DATABASE_IMPORT_RUNNING"),
            MaintenanceKind.STORAGE_MOVE, Map.of(MaintenanceKind.UPDATE, "STORAGE_UPDATE_INSTALLING",
                MaintenanceKind.DATABASE_MOVE, "STORAGE_DATABASE_MOVING", MaintenanceKind.PLUGIN_IMPORT, "STORAGE_IMPORT_RUNNING",
                MaintenanceKind.HOSTED_IMPORT, "STORAGE_IMPORT_RUNNING"),
            MaintenanceKind.PLUGIN_IMPORT, Map.of(MaintenanceKind.UPDATE, "IMPORT_UPDATE_INSTALLING",
                MaintenanceKind.DATABASE_MOVE, "IMPORT_DATABASE_MOVING", MaintenanceKind.STORAGE_MOVE, "IMPORT_STORAGE_MOVING",
                MaintenanceKind.HOSTED_IMPORT, "IMPORT_ACTIVE"),
            MaintenanceKind.HOSTED_IMPORT, Map.of(MaintenanceKind.UPDATE, "UPDATE_INSTALLING",
                MaintenanceKind.DATABASE_MOVE, "DATABASE_MOVING", MaintenanceKind.STORAGE_MOVE, "STORAGE_MOVING",
                MaintenanceKind.PLUGIN_IMPORT, "PLUGIN_IMPORT_ACTIVE"));

        expected.forEach((starting, row) -> row.forEach((running, code) ->
            assertThat(MaintenanceConflicts.between(starting, running)).as(starting + " while " + running)
                .hasValueSatisfying(conflict -> assertThat(conflict.code()).isEqualTo(code))));
    }

    @ParameterizedTest
    @EnumSource(value = MaintenanceKind.class, names = {"DATABASE_MOVE", "STORAGE_MOVE", "PLUGIN_IMPORT", "HOSTED_IMPORT"})
    void aRolloutRefusesAndIsRefusedLikeAnUpdate(MaintenanceKind other) {
        assertThat(MaintenanceConflicts.between(other, MaintenanceKind.SERVER_ROLLOUT)).map(MaintenanceConflict::code)
            .isEqualTo(MaintenanceConflicts.between(other, MaintenanceKind.UPDATE).map(MaintenanceConflict::code));
        assertThat(MaintenanceConflicts.between(MaintenanceKind.SERVER_ROLLOUT, other)).map(MaintenanceConflict::code)
            .isEqualTo(MaintenanceConflicts.between(MaintenanceKind.UPDATE, other).map(MaintenanceConflict::code));
    }

    @Test
    void thePanelInstallsItsUpdateUnderARollout() {
        MaintenanceOperations maintenance = TestMaintenance.none();

        try (MaintenanceLease rollout = maintenance.acquire(MaintenanceKind.SERVER_ROLLOUT);
             MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            assertThat(rollout.held()).isTrue();
            assertThat(update.held()).isTrue();
        }
    }

    @ParameterizedTest
    @EnumSource(MaintenanceKind.class)
    void eachRunningKindRefusesWhatTheTableRefuses(MaintenanceKind running) {
        MaintenanceOperations maintenance = TestMaintenance.with(TestMaintenance.activity(running, () -> true));

        for (MaintenanceKind starting : MaintenanceKind.values()) {
            Optional<MaintenanceConflict> expected = MaintenanceConflicts.between(starting, running);

            assertThat(maintenance.firstConflict(starting)).isEqualTo(expected);
            if (expected.isPresent()) {
                assertThatThrownBy(() -> maintenance.startDurable(starting, () -> true))
                    .isInstanceOfSatisfying(ConflictException.class,
                        refused -> assertThat(refused.getMachineCode()).isEqualTo(expected.get().code()));
            } else {
                assertThat(maintenance.startDurable(starting, () -> true)).isTrue();
            }
        }
    }

    @Test
    void anUpdateIsRefusedWhileAPluginImportRunsAndThatImportIsRefusedDuringAnUpdate() {
        AtomicBoolean importing = new AtomicBoolean(true);
        MaintenanceOperations maintenance = TestMaintenance.with(
            TestMaintenance.activity(MaintenanceKind.PLUGIN_IMPORT, importing::get));

        assertThatThrownBy(() -> maintenance.acquire(MaintenanceKind.UPDATE))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(MaintenanceConflicts.UPDATE_IMPORT_RUNNING));
        assertThat(maintenance.active(MaintenanceKind.UPDATE)).isFalse();

        importing.set(false);
        try (MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            AtomicBoolean started = new AtomicBoolean();
            assertThatThrownBy(() -> maintenance.startDurable(MaintenanceKind.PLUGIN_IMPORT, () -> started.getAndSet(true)))
                .isInstanceOfSatisfying(ConflictException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(MaintenanceConflicts.IMPORT_UPDATE_INSTALLING));
            assertThat(started).isFalse();
        }
    }

    @Test
    void aStorageMoveIsRefusedDuringAnUpdateAndAnUpdateDuringAStorageMove() {
        AtomicBoolean moving = new AtomicBoolean();
        MaintenanceOperations maintenance = TestMaintenance.with(TestMaintenance.activity(MaintenanceKind.STORAGE_MOVE, moving::get));

        try (MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            assertThat(maintenance.firstConflict(MaintenanceKind.STORAGE_MOVE)).hasValueSatisfying(conflict ->
                assertThat(conflict.code()).isEqualTo(MaintenanceConflicts.STORAGE_UPDATE_INSTALLING));
        }

        moving.set(true);
        assertThatThrownBy(() -> maintenance.acquire(MaintenanceKind.UPDATE))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(MaintenanceConflicts.UPDATE_STORAGE_MOVING));
    }

    @Test
    void aLeaseIsReleasedOnceHoweverOftenItIsClosed() {
        MaintenanceOperations maintenance = TestMaintenance.none();
        MaintenanceLease first = maintenance.acquire(MaintenanceKind.DATABASE_MOVE);

        assertThat(maintenance.active(MaintenanceKind.DATABASE_MOVE)).isTrue();
        assertThat(first.held()).isTrue();

        first.close();
        first.close();

        assertThat(first.held()).isFalse();
        assertThat(maintenance.active(MaintenanceKind.DATABASE_MOVE)).isFalse();
        try (MaintenanceLease second = maintenance.acquire(MaintenanceKind.DATABASE_MOVE)) {
            assertThat(maintenance.active(MaintenanceKind.DATABASE_MOVE)).isTrue();
        }
        assertThat(maintenance.active(MaintenanceKind.DATABASE_MOVE)).isFalse();
    }

    @Test
    void aStartThatFailsGivesItsLeaseBack() {
        MaintenanceOperations maintenance = TestMaintenance.none();

        assertThatThrownBy(() -> maintenance.begin(MaintenanceKind.UPDATE, lease -> {
            throw new IllegalStateException("refused");
        })).hasMessage("refused");

        assertThat(maintenance.active(MaintenanceKind.UPDATE)).isFalse();
        maintenance.acquire(MaintenanceKind.UPDATE).close();
    }

    @ParameterizedTest
    @EnumSource(MaintenanceKind.class)
    void onlyAnUpdateOrADatabaseMovePausesBulkWork(MaintenanceKind running) {
        MaintenanceOperations maintenance = TestMaintenance.with(TestMaintenance.activity(running, () -> true));

        assertThat(maintenance.pausesBulkWork())
            .isEqualTo(running == MaintenanceKind.UPDATE || running == MaintenanceKind.DATABASE_MOVE);
        assertThat(TestMaintenance.none().pausesBulkWork()).isFalse();
    }

    @Test
    void aHeldLeasePausesBulkWorkUntilItIsClosed() {
        MaintenanceOperations maintenance = TestMaintenance.none();

        try (MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            assertThat(maintenance.pausesBulkWork()).isTrue();
        }
        assertThat(maintenance.pausesBulkWork()).isFalse();
    }
}
