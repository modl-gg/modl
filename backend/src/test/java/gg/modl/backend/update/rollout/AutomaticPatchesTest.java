package gg.modl.backend.update.rollout;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.backup.BackupPolicy;
import gg.modl.backend.database.backup.NightlyBackups;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.maintenance.MaintenanceConflicts;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.check.OfferedRelease;
import gg.modl.backend.update.install.InstallProblem;
import gg.modl.backend.update.install.InstallStage;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.update.install.UpdateInstaller;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.backend.update.install.UpdateRoute;
import gg.modl.update.FailedUpdate;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import gg.modl.update.TestReleases;
import gg.modl.update.TransactionKind;
import gg.modl.update.UpdateFiles;
import gg.modl.update.UpdateTransaction;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AutomaticPatchesTest {
    private static final Instant FIVE = Instant.parse("2026-12-20T05:00:00Z");
    private static final ReleaseVersion RUNNING = ReleaseVersion.parse("3.0.0");

    @TempDir
    Path data;

    private final MutableClock clock = new MutableClock(FIVE);
    private final TestReleases signer = TestReleases.create();
    private final RememberedInstanceState repository = new RememberedInstanceState();
    private final OfferedRelease offered = mock(OfferedRelease.class);
    private final UpdatePlanner planner = mock(UpdatePlanner.class);
    private final UpdateInstaller installer = mock(UpdateInstaller.class);
    private final ServerRollouts rollouts = mock(ServerRollouts.class);

    @BeforeEach
    void everythingAllowsAPatch() {
        repository.updateSettings(true, false, true);
        when(planner.installsUpdates()).thenReturn(true);
        when(planner.route(any())).thenReturn(UpdateRoute.PANEL);
        when(installer.state()).thenReturn(InstallState.IDLE);
    }

    @Test
    void aPatchIsInstalledOneHourAfterTheBackupAndAtNoOtherHour() {
        SignedRelease patch = offer("3.0.1");
        AutomaticPatches patches = patches(BackupPolicy.of(7, 4));

        clock.advance(Duration.ofHours(-1));
        patches.installWhenDue();
        clock.advance(Duration.ofHours(2));
        patches.installWhenDue();
        verify(rollouts, never()).installPanelOnly(any(), any());

        clock.advance(Duration.ofHours(-1));
        patches.installWhenDue();
        verify(rollouts).installPanelOnly(patch, null);
    }

    @Test
    void theHourAfterALateBackupIsMidnight() {
        SignedRelease patch = offer("3.0.1");
        clock.advance(Duration.ofHours(-5));

        patches(BackupPolicy.of(7, 23)).installWhenDue();

        verify(rollouts).installPanelOnly(patch, null);
    }

    @Test
    void nothingIsInstalledWhileTheSettingIsOff() {
        offer("3.0.1");
        repository.updateSettings(true, false, false);

        assertNothingInstalled();
    }

    @Test
    void anotherLineIsNeverInstalledByItself() {
        offer("3.1.0");

        assertNothingInstalled();
    }

    @Test
    void aPatchThisInstallationCannotInstallIsLeftAlone() {
        offer("3.0.1");
        when(planner.route(any())).thenReturn(UpdateRoute.NOT_HERE);

        assertNothingInstalled();
    }

    @Test
    void aPatchThatFailedOnceIsNotTriedEveryNight() throws Exception {
        offer("3.0.1");
        when(installer.state()).thenReturn(new InstallState(InstallStage.FAILED, "3.0.1", InstallProblem.PREPARATION, 0));
        assertNothingInstalled();

        when(installer.state()).thenReturn(InstallState.IDLE);
        new UpdateFiles(data).writeLastFailure(FailedUpdate.of(UpdateTransaction.builder("failed", TransactionKind.JAR, RUNNING,
            ReleaseVersion.parse("3.0.1"), FIVE).build(), FIVE, false));
        assertNothingInstalled();
    }

    @Test
    void aFailedDownloadIsTriedAgainAndAConflictWaitsForTheNextNight() {
        SignedRelease patch = offer("3.0.1");
        when(installer.state()).thenReturn(new InstallState(InstallStage.FAILED, "3.0.1", InstallProblem.DOWNLOAD, 0));
        AutomaticPatches patches = patches(BackupPolicy.of(7, 4));
        doThrow(new ConflictException("busy", MaintenanceConflicts.UPDATE_IMPORT_RUNNING)).doNothing()
            .when(rollouts).installPanelOnly(any(), any());

        patches.installWhenDue();
        clock.advance(Duration.ofDays(1));
        patches.installWhenDue();

        verify(rollouts, times(2)).installPanelOnly(eq(patch), any());
    }

    @Test
    void aRunningRolloutIsNeverReplacedByAPatch() {
        offer("3.0.1");
        repository.startRollout("3.1.0", "{}", Instant.EPOCH);

        assertNothingInstalled();
    }

    private void assertNothingInstalled() {
        patches(BackupPolicy.of(7, 4)).installWhenDue();
        verify(rollouts, never()).installPanelOnly(any(), any());
    }

    private SignedRelease offer(String version) {
        try {
            SignedRelease release = SignedRelease.verify(signer.envelope(TestReleases.manifest(version)), signer.keys());
            when(offered.newerThan(eq(RUNNING), any())).thenReturn(Optional.of(release));
            return release;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private AutomaticPatches patches(BackupPolicy backups) {
        NightlyBackups nightly = mock(NightlyBackups.class);
        when(nightly.zone()).thenReturn(ZoneOffset.UTC);
        ScheduledDatabaseJobs jobs = mock(ScheduledDatabaseJobs.class);
        when(jobs.run(anyString(), any())).thenAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return true;
        });
        return new AutomaticPatches(repository, new ImmediateUnitOfWork(), offered, planner, installer, rollouts, new UpdateFiles(data),
            backups, nightly, jobs, ReleaseBuild.of(RUNNING, RUNNING), clock);
    }
}
