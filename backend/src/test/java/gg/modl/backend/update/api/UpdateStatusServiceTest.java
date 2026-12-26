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
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.check.CheckPolicy;
import gg.modl.backend.update.check.OfferedRelease;
import gg.modl.backend.update.check.ReleaseChecker;
import gg.modl.backend.update.check.ReleaseEnvelopes;
import gg.modl.backend.update.compat.RefusedServers;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.update.install.UpdateInstaller;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.ReleaseChannelState;
import gg.modl.update.ReleaseVerificationException;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import gg.modl.update.TestReleases;
import gg.modl.update.UpdateFiles;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class UpdateStatusServiceTest {
    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));
    private static final String OWNER = "owner@example.com";

    private final UnitOfWork unitOfWork = mock(UnitOfWork.class);
    private final OfferedRelease offered = mock(OfferedRelease.class);
    private final UpdateInstaller installer = mock(UpdateInstaller.class);
    private final TestReleases signer = TestReleases.create();

    @Test
    void aReleaseThisInstallationCannotInstallIsRefusedWithTheWayToUpdate() {
        SignedRelease release = offer("3.0.1");

        assertThatThrownBy(() -> service(new DeploymentProfile.Unmanaged()).install("3.0.1", true, OWNER))
            .isInstanceOfSatisfying(ConflictException.class, refused -> {
                assertThat(refused.getMachineCode()).isEqualTo(UpdateErrors.NOT_INSTALLABLE);
                assertThat(refused.getMessage()).contains("Replace modl with modl " + release.version());
            });
        verify(installer, never()).install(any());
    }

    @Test
    void anotherMinorVersionNeedsThePluginUpdateConfirmed() {
        offer("3.1.0");
        UpdateStatusService service = service(jar());

        assertThatThrownBy(() -> service.install("3.1.0", false, OWNER))
            .isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(UpdateErrors.PLUGIN_ACK_REQUIRED));
        verify(installer, never()).install(any());

        service.install("3.1.0", true, OWNER);
        verify(installer).install(any());
    }

    @Test
    void anInstallableReleaseIsHandedToTheInstaller() {
        offer("3.0.1");

        service(jar()).install("3.0.1", false, OWNER);

        verify(installer).install(any());
    }

    private SignedRelease offer(String version) {
        SignedRelease release;
        try {
            release = SignedRelease.verify(signer.envelope(TestReleases.manifest(version)), signer.keys());
        } catch (ReleaseVerificationException e) {
            throw new IllegalStateException(e);
        }
        when(unitOfWork.<Optional<InstanceState>>read(any())).thenReturn(Optional.of(mock(InstanceState.class)));
        when(offered.newerThan(any(), any())).thenReturn(Optional.of(release));
        when(installer.state()).thenReturn(InstallState.IDLE);
        return release;
    }

    private DeploymentProfile jar() {
        return new DeploymentProfile.SupervisedJar(LauncherProtocol.parse("version=3.0.0;capabilities=restart,update;keys="
            + signer.keyId()));
    }

    private UpdateStatusService service(DeploymentProfile profile) {
        return new UpdateStatusService(mock(InstanceStateRepository.class), unitOfWork, mock(ReleaseChecker.class),
            mock(CheckPolicy.class), offered, installer, mock(UpdateFiles.class), mock(UpdateProperties.class), profile,
            new UpdatePlanner(profile, BUILD, () -> 21), BUILD, instance(), mock(RefusedServers.class),
            mock(PanelActionAuditor.class));
    }

    private static InstanceContext instance() {
        InstanceContext instance = mock(InstanceContext.class);
        when(instance.instance()).thenReturn(mock(Server.class));
        return instance;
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

    @Test
    void aReleaseFoundThroughAMirrorLinksToItsPageOnGitHub() throws Exception {
        UpdateProperties mirror = new UpdateProperties(null, null, null, "https://mirror.example/modl", null);
        SignedRelease release = SignedRelease.verify(signer.envelope(TestReleases.manifest("3.0.1")), signer.keys());

        UpdateStatus status = statusService(checkPolicy(null, true), true, mirror, Optional.of(release)).status();

        assertThat(status.release()).isNotNull().extracting(UpdateStatus.OfferedUpdate::releaseUrl)
            .isEqualTo("https://github.com/modl-gg/modl/releases/tag/v3.0.1");
    }

    private static CheckPolicy checkPolicy(@Nullable Boolean configured, boolean keys) {
        ReleaseEnvelopes envelopes = mock(ReleaseEnvelopes.class);
        when(envelopes.hasKeys()).thenReturn(keys);
        return new CheckPolicy(new UpdateProperties(configured, null, null, null, null), envelopes);
    }

    private UpdateStatusService statusService(CheckPolicy policy, boolean storedChecks) {
        return statusService(policy, storedChecks, UpdateProperties.defaults(), Optional.empty());
    }

    private UpdateStatusService statusService(CheckPolicy policy, boolean storedChecks, UpdateProperties properties,
                                              Optional<SignedRelease> release) {
        InstanceStateRepository repository = mock(InstanceStateRepository.class);
        when(repository.find()).thenReturn(Optional.of(state(storedChecks, false)));
        when(offered.newerThan(any(), any())).thenReturn(release);
        when(installer.state()).thenReturn(InstallState.IDLE);
        DeploymentProfile profile = new DeploymentProfile.Docker();
        return new UpdateStatusService(repository, new ImmediateUnitOfWork(), mock(ReleaseChecker.class), policy,
            offered, installer, mock(UpdateFiles.class), properties, profile,
            new UpdatePlanner(profile, BUILD, () -> 21), BUILD, mock(InstanceContext.class),
            mock(RefusedServers.class), mock(PanelActionAuditor.class));
    }

    private UpdateStatusService settingsService(InstanceStateRepository repository, PanelActionAuditor auditor) {
        DeploymentProfile profile = new DeploymentProfile.Docker();
        return new UpdateStatusService(repository, new ImmediateUnitOfWork(), mock(ReleaseChecker.class), mock(CheckPolicy.class),
            offered, installer, mock(UpdateFiles.class), mock(UpdateProperties.class), profile,
            new UpdatePlanner(profile, BUILD, () -> 21), BUILD, mock(InstanceContext.class),
            mock(RefusedServers.class), auditor);
    }

    private static InstanceState state(boolean checksEnabled, boolean includePrereleases) {
        return new InstanceState("3.0.0", Instant.EPOCH, checksEnabled, includePrereleases, null, null, 0, null,
            ReleaseChannelState.EMPTY, ReleaseChannelState.EMPTY, null, null, null);
    }
}
