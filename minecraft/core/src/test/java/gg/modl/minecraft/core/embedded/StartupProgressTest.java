package gg.modl.minecraft.core.embedded;

import gg.modl.update.EmbeddedUpdateContract;
import gg.modl.update.UpdatePhase;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupProgressTest {
    private final AtomicLong now = new AtomicLong();
    private final StartupProgress progress = new StartupProgress(now::get);

    @Test
    void aRestoreGetsTheSameBudgetAsABackup() {
        progress.beginStart();

        progress.reportPhase(EmbeddedUpdateContract.PHASE_RESTORE_HEARTBEAT);

        assertTrue(progress.updating());
        assertEquals(StartupProgress.BACKUP_STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());
    }

    @Test
    void backupPhasesGetTheLongBudgetAndMigrationTheUpdateBudget() {
        progress.reportPhase(UpdatePhase.BACKING_UP.name());
        assertEquals(StartupProgress.BACKUP_STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());

        progress.reportPhase(EmbeddedUpdateContract.PHASE_BACKUP_HEARTBEAT);
        assertEquals(StartupProgress.BACKUP_STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());

        progress.reportPhase(UpdatePhase.MIGRATING.name());
        assertEquals(StartupProgress.UPDATE_STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());
    }

    @Test
    void aStartupHeartbeatAdvancesWithoutSwitchingToTheUpdateBudget() {
        progress.beginStart();
        now.addAndGet(TimeUnit.SECONDS.toNanos(170));

        progress.reportPhase(EmbeddedUpdateContract.PHASE_STARTUP_HEARTBEAT);

        assertEquals(0, progress.idleNanos());
        assertFalse(progress.updating());
        assertEquals(StartupProgress.STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());
    }

    @Test
    void aStartupHeartbeatDuringAnUpdateKeepsTheUpdateBudget() {
        progress.reportPhase(UpdatePhase.MIGRATING.name());

        progress.reportPhase(EmbeddedUpdateContract.PHASE_STARTUP_HEARTBEAT);

        assertTrue(progress.updating());
        assertEquals(StartupProgress.UPDATE_STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());
    }

    @Test
    void aNewStartReturnsToTheStartupBudget() {
        progress.reportPhase(EmbeddedUpdateContract.PHASE_RESTORE_HEARTBEAT);

        progress.beginStart();

        assertEquals(StartupProgress.STALL_TIMEOUT_SECONDS, progress.stallTimeoutSeconds());
    }
}
