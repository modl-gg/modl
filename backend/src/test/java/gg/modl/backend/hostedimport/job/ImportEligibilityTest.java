package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.hostedimport.model.ImportBlocker;
import gg.modl.backend.hostedimport.repository.ImportTargetRepository;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceLease;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.maintenance.TestMaintenance;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class ImportEligibilityTest {
    private final AtomicBoolean movingFiles = new AtomicBoolean();
    private final AtomicBoolean pluginImporting = new AtomicBoolean();
    private final AtomicBoolean hostedImporting = new AtomicBoolean();
    private final MaintenanceOperations maintenance = TestMaintenance.with(
        TestMaintenance.activity(MaintenanceKind.STORAGE_MOVE, movingFiles::get),
        TestMaintenance.activity(MaintenanceKind.PLUGIN_IMPORT, pluginImporting::get),
        TestMaintenance.activity(MaintenanceKind.HOSTED_IMPORT, hostedImporting::get));
    private final ImportEligibility eligibility = new ImportEligibility(mock(ImportTargetRepository.class), maintenance,
        Clock.fixed(Instant.parse("2026-11-22T00:00:00Z"), ZoneOffset.UTC));
    private final Server server = TestServers.server("Server", "owner@example.com");

    @Test
    void anImportCannotStartWhileTheDatabaseMoves() {
        try (MaintenanceLease move = maintenance.acquire(MaintenanceKind.DATABASE_MOVE)) {
            assertThat(eligibility.dataBlockers(server)).contains(ImportBlocker.DATABASE_MOVING);
        }
        assertThat(eligibility.dataBlockers(server)).doesNotContain(ImportBlocker.DATABASE_MOVING);
    }

    @Test
    void anImportCannotStartWhileAnUpdateIsInstalled() {
        try (MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            assertThat(eligibility.dataBlockers(server)).contains(ImportBlocker.UPDATE_INSTALLING);
        }
        assertThat(eligibility.dataBlockers(server)).doesNotContain(ImportBlocker.UPDATE_INSTALLING);
    }

    @Test
    void aRolloutThatInstallsItsUpdateBlocksAnImportOnce() {
        try (MaintenanceLease rollout = maintenance.acquire(MaintenanceKind.SERVER_ROLLOUT);
             MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            assertThat(eligibility.dataBlockers(server)).containsOnlyOnce(ImportBlocker.UPDATE_INSTALLING);
        }
    }

    @Test
    void anImportCannotStartWhileUploadedFilesAreMovingToAnotherStorage() {
        movingFiles.set(true);

        assertThat(eligibility.dataBlockers(server)).contains(ImportBlocker.STORAGE_MOVING);
    }

    @Test
    void aRunningPluginImportBlocksButTheHostedImportItselfDoesNot() {
        hostedImporting.set(true);
        assertThat(eligibility.dataBlockers(server)).doesNotContain(ImportBlocker.PLUGIN_IMPORT_ACTIVE);

        pluginImporting.set(true);
        assertThat(eligibility.dataBlockers(server)).contains(ImportBlocker.PLUGIN_IMPORT_ACTIVE);
    }

    @Test
    void settledStorageDoesNotBlockAnImport() {
        assertThat(eligibility.dataBlockers(server)).doesNotContain(ImportBlocker.STORAGE_MOVING);
    }
}
