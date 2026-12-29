package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.maintenance.MaintenanceConflicts;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.maintenance.TestMaintenance;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.update.TestReleases;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DefaultUpdateInstallerTest {
    @TempDir
    Path data;

    private final TestReleases signer = TestReleases.create();

    @Test
    void theAuditDescriptionNamesTheVersionsButNotTheRequester() {
        String description = UpdateAudit.startedDescription(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.1"));

        assertThat(description).isEqualTo("Update from modl 3.0.0 to 3.0.1 started");
        assertThat(description).doesNotContain("@").doesNotContain("by");
    }

    @Test
    void anUpdateIsRefusedWhileAPluginImportRuns() throws Exception {
        MaintenanceOperations maintenance = TestMaintenance.with(TestMaintenance.activity(MaintenanceKind.PLUGIN_IMPORT, () -> true));
        DefaultUpdateInstaller installer = installer(maintenance, new UpdateFiles(data), () -> {
        });
        try {
            assertThatThrownBy(() -> installer.install(new InstallCommand(release("3.0.1"), "owner")))
                .isInstanceOfSatisfying(ConflictException.class,
                    e -> assertThat(e.getMachineCode()).isEqualTo(MaintenanceConflicts.UPDATE_IMPORT_RUNNING));
            assertThat(maintenance.active(MaintenanceKind.UPDATE)).isFalse();
        } finally {
            installer.stop();
        }
    }

    @Test
    void anUpdateIsRefusedWhileTheDatabaseOrStorageMoves() throws Exception {
        assertRefused(MaintenanceKind.DATABASE_MOVE, MaintenanceConflicts.UPDATE_DATABASE_MOVING);
        assertRefused(MaintenanceKind.STORAGE_MOVE, MaintenanceConflicts.UPDATE_STORAGE_MOVING);
        assertRefused(MaintenanceKind.HOSTED_IMPORT, MaintenanceConflicts.UPDATE_IMPORT_RUNNING);
    }

    private void assertRefused(MaintenanceKind running, String code) throws Exception {
        MaintenanceOperations maintenance = TestMaintenance.with(TestMaintenance.activity(running, () -> true));
        DefaultUpdateInstaller installer = installer(maintenance, new UpdateFiles(data), () -> {
        });
        try {
            assertThatThrownBy(() -> installer.install(new InstallCommand(release("3.0.1"), "owner")))
                .as(running.name())
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.getMachineCode()).isEqualTo(code));
        } finally {
            installer.stop();
        }
    }

    @Test
    void aDamagedUpdateStateRefusesTheInstallAndReleasesTheLease() throws Exception {
        UpdateFiles files = new UpdateFiles(data);
        Files.createDirectories(files.root());
        Files.writeString(files.pendingFile(), "{");
        MaintenanceOperations maintenance = TestMaintenance.none();
        DefaultUpdateInstaller installer = installer(maintenance, files, () -> {
        });
        try {
            assertThatThrownBy(() -> installer.install(new InstallCommand(release("3.0.1"), "owner")))
                .isInstanceOfSatisfying(ConflictException.class,
                    e -> assertThat(e.getMachineCode()).isEqualTo(UpdateErrors.STATE_DAMAGED));
            assertThat(maintenance.active(MaintenanceKind.UPDATE)).isFalse();
        } finally {
            installer.stop();
        }
    }

    @Test
    void theUpdateLeaseIsHeldFromInstallUntilTheRestart() throws Exception {
        UpdateFiles files = new UpdateFiles(data);
        MaintenanceOperations maintenance = TestMaintenance.none();
        CountDownLatch restarted = new CountDownLatch(1);
        AtomicBoolean leaseHeldAtRestart = new AtomicBoolean();
        DefaultUpdateInstaller installer = installer(maintenance, files, () -> {
            leaseHeldAtRestart.set(maintenance.active(MaintenanceKind.UPDATE));
            restarted.countDown();
        });
        try {
            installer.install(new InstallCommand(release("3.0.1"), "owner"));

            assertThat(restarted.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(leaseHeldAtRestart).isTrue();
            assertThat(maintenance.active(MaintenanceKind.UPDATE)).isTrue();
            assertThatThrownBy(() -> maintenance.acquire(MaintenanceKind.PLUGIN_IMPORT))
                .isInstanceOfSatisfying(ConflictException.class,
                    e -> assertThat(e.getMachineCode()).isEqualTo(MaintenanceConflicts.IMPORT_UPDATE_INSTALLING));
            assertThatThrownBy(() -> installer.install(new InstallCommand(release("3.0.2"), "owner")))
                .isInstanceOfSatisfying(ConflictException.class,
                    e -> assertThat(e.getMachineCode()).isEqualTo(UpdateErrors.IN_PROGRESS));
            UpdateTransaction pending = files.readPending();
            assertThat(pending.kind()).isEqualTo(TransactionKind.JAR);
        } finally {
            installer.stop();
        }
    }

    private DefaultUpdateInstaller installer(MaintenanceOperations maintenance, UpdateFiles files, Runnable restart) {
        InstallPreflight preflight = new InstallPreflight(data.resolve("backups"), () -> 0L, () -> {
        });
        UpdateStager stager = new UpdateStager(TestProfiles.jar("3.0.0", Set.of(signer.keyId())), UpdateStagerTest.BUILD, files,
            ReleaseTrust.of(signer.keys(), files), mock(ArtifactDownloader.class), preflight, false, (description, requestedBy) -> {
            }, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        return new DefaultUpdateInstaller(Optional.of(new JarUpdateHost(restart)), stager, maintenance, Duration.ZERO);
    }

    private SignedRelease release(String version) throws Exception {
        return SignedRelease.verify(signer.envelope(TestReleases.manifest(version)), signer.keys());
    }
}
