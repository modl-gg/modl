package gg.modl.backend.update.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.databasemove.DatabaseMoves;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.migration.service.ImportExclusion;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.update.DeploymentDetector;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.check.CheckPolicy;
import gg.modl.backend.update.check.OfferedRelease;
import gg.modl.backend.update.check.ReleaseChecker;
import gg.modl.backend.update.check.ReleaseEnvelopes;
import gg.modl.backend.update.check.SignedTestRelease;
import gg.modl.backend.update.compat.CompatibilityOverview;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.update.install.Installability;
import gg.modl.backend.update.install.UpdateInstaller;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.ReleaseChannelState;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import gg.modl.update.UpdateFiles;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class UpdateStatusServiceTest {
    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));
    private static final String OWNER = "owner@example.com";

    private final UnitOfWork unitOfWork = mock(UnitOfWork.class);
    private final OfferedRelease offered = mock(OfferedRelease.class);
    private final UpdateInstaller installer = mock(UpdateInstaller.class);
    private final DatabaseMoves databaseMoves = mock(DatabaseMoves.class);
    private final ImportExclusion exclusion = new ImportExclusion();
    private final UpdateStatusService service = new UpdateStatusService(mock(InstanceStateRepository.class), unitOfWork,
        mock(ReleaseChecker.class), mock(CheckPolicy.class), offered, installer, mock(UpdateFiles.class), mock(UpdateProperties.class),
        new DeploymentDetector(DeploymentDetector.EMBEDDED), BUILD, mock(InstanceContext.class), mock(CompatibilityOverview.class),
        mock(PanelActionAuditor.class), databaseMoves, exclusion);

    @Test
    void anInstallWaitsForADatabaseMove() throws Exception {
        SignedRelease release = new SignedTestRelease().release("3.0.1", "3.0.0");
        when(unitOfWork.<Optional<InstanceState>>read(any())).thenReturn(Optional.of(mock(InstanceState.class)));
        when(offered.newerThan(any(), any())).thenReturn(Optional.of(release));
        when(installer.state()).thenReturn(InstallState.IDLE);
        when(databaseMoves.isMovingDatabase()).thenReturn(true);

        assertThatThrownBy(() -> service.install("3.0.1", false, OWNER))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(UpdateErrors.DATABASE_MOVING));
        verify(installer, never()).install(any());
    }

    @Test
    void aReleaseCandidateNeedsThePluginUpdateConfirmed() throws Exception {
        SignedRelease release = new SignedTestRelease().release("3.0.1-rc.1", "3.0.0");
        when(unitOfWork.<Optional<InstanceState>>read(any())).thenReturn(Optional.of(mock(InstanceState.class)));
        when(offered.newerThan(any(), any())).thenReturn(Optional.of(release));
        when(installer.state()).thenReturn(InstallState.IDLE);
        when(installer.availability(release)).thenReturn(Installability.AVAILABLE);

        assertThatThrownBy(() -> service.install("3.0.1-rc.1", false, OWNER))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(UpdateErrors.PLUGIN_ACK_REQUIRED));
        verify(installer, never()).install(any());
    }

    @Test
    void anInstallChecksForAMoveUnderTheExclusionAMoveIsReservedIn() throws Exception {
        SignedRelease release = new SignedTestRelease().release("3.0.1", "3.0.0");
        AtomicBoolean moving = new AtomicBoolean();
        CountDownLatch reserving = new CountDownLatch(1);
        CountDownLatch installRequested = new CountDownLatch(1);
        when(unitOfWork.<Optional<InstanceState>>read(any())).thenReturn(Optional.of(mock(InstanceState.class)));
        when(offered.newerThan(any(), any())).thenAnswer(invocation -> {
            installRequested.countDown();
            return Optional.of(release);
        });
        when(installer.state()).thenReturn(InstallState.IDLE);
        when(databaseMoves.isMovingDatabase()).thenAnswer(invocation -> moving.get());
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> move = threads.submit(() -> exclusion.runExclusively(() -> {
                reserving.countDown();
                awaitQuietly(installRequested);
                moving.set(true);
            }));
            reserving.await(10, TimeUnit.SECONDS);
            Future<?> install = threads.submit(() -> service.install("3.0.1", false, OWNER));

            move.get(10, TimeUnit.SECONDS);
            assertThatThrownBy(() -> install.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .extracting(Throwable::getCause)
                .isInstanceOfSatisfying(ConflictException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(UpdateErrors.DATABASE_MOVING));
            verify(installer, never()).install(any());
        } finally {
            threads.shutdownNow();
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void savingUnchangedSettingsWritesNothingAndRecordsNoAuditEntry() {
        InstanceStateRepository repository = mock(InstanceStateRepository.class);
        PanelActionAuditor auditor = mock(PanelActionAuditor.class);
        when(repository.find()).thenReturn(Optional.of(state(true, false)));

        settingsService(repository, auditor).saveSettings(true, false, OWNER);

        verify(repository, never()).updateSettings(anyBoolean(), anyBoolean());
        verify(auditor, never()).recordStaffAction(any(), any(), anyString());
    }

    @Test
    void aChangedSettingIsStoredAndAuditedWithItsOldAndNewValues() {
        InstanceStateRepository repository = mock(InstanceStateRepository.class);
        PanelActionAuditor auditor = mock(PanelActionAuditor.class);
        when(repository.find()).thenReturn(Optional.of(state(true, false)));

        settingsService(repository, auditor).saveSettings(true, true, OWNER);

        verify(repository).updateSettings(true, true);
        verify(auditor).recordStaffAction(any(), eq(OWNER),
            eq("Changed update settings: automatic checks on to on, pre-releases off to on"));
    }

    @Test
    void theStatusOffersAManualCheckExactlyWhenTheCheckerWouldRunOne() {
        for (Boolean configured : new Boolean[] {null, true, false}) {
            for (boolean keys : new boolean[] {true, false}) {
                for (boolean stored : new boolean[] {true, false}) {
                    CheckPolicy policy = checkPolicy(configured, keys);
                    UpdateStatus status = statusService(policy, stored).status();

                    assertThat(status.checksEnabled() || !status.checksManagedByConfig())
                        .as("MODL_UPDATE_CHECK=%s, release keys %s, stored checks %s", configured, keys, stored)
                        .isEqualTo(policy.checksAvailable());
                }
            }
        }
    }

    private static CheckPolicy checkPolicy(@Nullable Boolean configured, boolean keys) {
        ReleaseEnvelopes envelopes = mock(ReleaseEnvelopes.class);
        when(envelopes.hasKeys()).thenReturn(keys);
        return new CheckPolicy(new UpdateProperties(configured, null, null, null, null), envelopes);
    }

    private UpdateStatusService statusService(CheckPolicy policy, boolean storedChecks) {
        InstanceStateRepository repository = mock(InstanceStateRepository.class);
        when(repository.find()).thenReturn(Optional.of(state(storedChecks, false)));
        when(offered.newerThan(any(), any())).thenReturn(Optional.empty());
        when(installer.state()).thenReturn(InstallState.IDLE);
        return new UpdateStatusService(repository, new ImmediateUnitOfWork(), mock(ReleaseChecker.class), policy,
            offered, installer, mock(UpdateFiles.class), UpdateProperties.defaults(),
            new DeploymentDetector(DeploymentDetector.EMBEDDED), BUILD, mock(InstanceContext.class),
            mock(CompatibilityOverview.class), mock(PanelActionAuditor.class), databaseMoves, exclusion);
    }

    private UpdateStatusService settingsService(InstanceStateRepository repository, PanelActionAuditor auditor) {
        return new UpdateStatusService(repository, new ImmediateUnitOfWork(), mock(ReleaseChecker.class), mock(CheckPolicy.class),
            offered, installer, mock(UpdateFiles.class), mock(UpdateProperties.class),
            new DeploymentDetector(DeploymentDetector.EMBEDDED), BUILD, mock(InstanceContext.class),
            mock(CompatibilityOverview.class), auditor, databaseMoves, exclusion);
    }

    private static InstanceState state(boolean checksEnabled, boolean includePrereleases) {
        return new InstanceState("3.0.0", Instant.EPOCH, checksEnabled, includePrereleases, null, null, 0, null,
            ReleaseChannelState.EMPTY, ReleaseChannelState.EMPTY, null, null, null);
    }
}
