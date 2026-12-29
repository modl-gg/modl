package gg.modl.backend.update.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import gg.modl.backend.update.rollout.RolloutProgress;
import gg.modl.backend.support.TestCredentials;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.proto.modl.v1.UpdateStatusResponse;
import gg.modl.proto.modl.v1.InstallAvailability;
import gg.modl.proto.modl.v1.ServerRolloutPhase;
import gg.modl.proto.modl.v1.ServerUpdate;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.backend.server.connection.KnownServer;
import gg.modl.backend.update.state.StoredRollout;
import gg.modl.backend.database.unit.UnitOfWork;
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
import gg.modl.backend.update.rollout.ServerRollouts;
import gg.modl.backend.server.connection.KnownServers;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.ReleaseChannelState;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.TestReleases;
import gg.modl.update.state.UpdateFiles;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class UpdateStatusServiceTest {
    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));
    private static final String OWNER = "owner@example.com";

    private final UnitOfWork unitOfWork = mock(UnitOfWork.class);
    private final OfferedRelease offered = mock(OfferedRelease.class);
    private final ServerRollouts rollouts = mock(ServerRollouts.class);
    private final KnownServers servers = mock(KnownServers.class);
    private final TestReleases signer = TestReleases.create();

    @Test
    void aReleaseThisInstallationCannotInstallIsRefusedWithTheWayToUpdate() {
        SignedRelease release = offer("3.0.1");

        assertThatThrownBy(() -> service(new DeploymentProfile.Unmanaged()).install("3.0.1", OWNER))
            .isInstanceOfSatisfying(ConflictException.class, refused -> {
                assertThat(refused.getMachineCode()).isEqualTo(UpdateErrors.NOT_INSTALLABLE);
                assertThat(refused.getMessage()).contains("Replace modl with modl " + release.version());
            });
        verify(rollouts, never()).installPanelOnly(any(), any());
    }

    @Test
    void anotherMinorVersionIsInstalledTogetherWithTheServers() {
        SignedRelease release = offer("3.1.0");

        service(jar()).install("3.1.0", OWNER);

        verify(rollouts).start(release, OWNER);
        verify(rollouts, never()).installPanelOnly(any(), any());
    }

    @Test
    void theAnswerListsRefusedServersAndTheRunningRollout() {
        offer("3.1.0");
        Instant startedAt = Instant.parse("2026-12-20T10:00:00Z");
        when(rollouts.progress()).thenReturn(Optional.of(new RolloutProgress(new StoredRollout("3.1.0", "{}", startedAt, true, true), true)));
        when(servers.current()).thenReturn(List.of(
            new KnownServer("proxy-id", "Proxy", "VELOCITY", "3.1.0", ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(),
                KnownServer.Contact.REFUSED, null,
                startedAt, startedAt),
            new KnownServer("lobby-id", "lobby", "PAPER", "3.0.0", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"),
                KnownServer.Contact.GONE,
                PluginUpdateReport.blocked(ReleaseVersion.parse("3.1.0"), new UnmetRequirement("java", "25", "21")), startedAt, startedAt)));

        UpdateStatusResponse response = UpdateProtoMapper.toResponse(service(jar()).status());

        assertThat(response.getRelease().getInstallAvailability()).isEqualTo(InstallAvailability.INSTALL_AVAILABILITY_WITH_SERVERS);
        assertThat(response.getRollout().getVersion()).isEqualTo("3.1.0");
        assertThat(response.getRollout().getPanelReady()).isTrue();
        assertThat(response.getRollout().getContinued()).isTrue();
        assertThat(response.getRollout().getPhase()).isEqualTo(ServerRolloutPhase.SERVER_ROLLOUT_PHASE_RESTARTING);
        assertThat(response.getServersList()).extracting(ServerUpdate::getName, ServerUpdate::getConnected, ServerUpdate::hasUpdate)
            .containsExactly(tuple("Proxy", true, false), tuple("lobby", false, true));
        assertThat(response.getServersList()).extracting(ServerUpdate::getId, ServerUpdate::getRequirementLabel)
            .containsExactly(tuple("proxy-id", ""), tuple("lobby-id", "Java"));
    }

    @Test
    void theRolloutActionsNameTheOwner() {
        offer("3.1.0");
        UpdateStatusService service = service(jar());

        service.cancelRollout(OWNER);
        service.continueRollout(OWNER);
        service.retryServers(OWNER);

        verify(rollouts).cancel(OWNER);
        verify(rollouts).continueWithoutWaiting(OWNER);
        verify(rollouts).retry(OWNER);
    }

    @Test
    void anInstallableReleaseIsHandedToTheInstaller() {
        offer("3.0.1");

        service(jar()).install("3.0.1", OWNER);

        verify(rollouts).installPanelOnly(any(), eq(OWNER));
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
        when(rollouts.installState()).thenReturn(InstallState.IDLE);
        return release;
    }

    private DeploymentProfile jar() {
        return new DeploymentProfile.SupervisedJar(LauncherProtocol.parse("version=3.0.0;capabilities=restart,update;keys="
            + signer.keyId()));
    }

    private UpdateStatusService service(DeploymentProfile profile) {
        return new UpdateStatusService(mock(InstanceStateRepository.class), unitOfWork, mock(ReleaseChecker.class),
            mock(CheckPolicy.class), offered, rollouts, servers, mock(UpdateFiles.class), mock(UpdateProperties.class), profile,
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

        settingsService(repository, auditor).saveSettings(true, false, true, OWNER);

        verify(repository, never()).updateSettings(anyBoolean(), anyBoolean(), anyBoolean());
        verify(auditor, never()).recordStaffAction(any(), any(), anyString());
    }

    @Test
    void aChangedSettingIsStoredAndAuditedWithItsOldAndNewValues() {
        InstanceStateRepository repository = mock(InstanceStateRepository.class);
        PanelActionAuditor auditor = mock(PanelActionAuditor.class);
        when(repository.find()).thenReturn(Optional.of(state(true, false)));

        settingsService(repository, auditor).saveSettings(true, true, true, OWNER);

        verify(repository).updateSettings(true, true, false);
        verify(auditor).recordStaffAction(any(), eq(OWNER),
            eq("Changed update settings: automatic checks on to on, pre-releases off to on, automatic patch releases off to off"));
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

    @Test
    void automaticPatchesAreStoredOnlyWhereThePanelInstallsUpdates() {
        InstanceStateRepository repository = mock(InstanceStateRepository.class);
        PanelActionAuditor auditor = mock(PanelActionAuditor.class);
        when(repository.find()).thenReturn(Optional.of(state(true, false)));

        settingsService(repository, auditor, jar()).saveSettings(true, false, true, OWNER);

        verify(repository).updateSettings(true, false, true);
        verify(auditor).recordStaffAction(any(), eq(OWNER), eq("Changed update settings: automatic checks on to on, pre-releases off to off,"
            + " automatic patch releases off to on"));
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
        when(rollouts.installState()).thenReturn(InstallState.IDLE);
        DeploymentProfile profile = new DeploymentProfile.Docker();
        return new UpdateStatusService(repository, new ImmediateUnitOfWork(), mock(ReleaseChecker.class), policy,
            offered, rollouts, servers, mock(UpdateFiles.class), properties, profile,
            new UpdatePlanner(profile, BUILD, () -> 21), BUILD, instance(),
            mock(RefusedServers.class), mock(PanelActionAuditor.class));
    }

    private UpdateStatusService settingsService(InstanceStateRepository repository, PanelActionAuditor auditor) {
        return settingsService(repository, auditor, new DeploymentProfile.Docker());
    }

    private UpdateStatusService settingsService(InstanceStateRepository repository, PanelActionAuditor auditor, DeploymentProfile profile) {
        return new UpdateStatusService(repository, new ImmediateUnitOfWork(), mock(ReleaseChecker.class), mock(CheckPolicy.class),
            offered, rollouts, servers, mock(UpdateFiles.class), mock(UpdateProperties.class), profile,
            new UpdatePlanner(profile, BUILD, () -> 21), BUILD, mock(InstanceContext.class),
            mock(RefusedServers.class), auditor);
    }

    private static InstanceState state(boolean checksEnabled, boolean includePrereleases) {
        return new InstanceState("3.0.0", Instant.EPOCH, checksEnabled, includePrereleases, null, null, 0, null,
            ReleaseChannelState.EMPTY, ReleaseChannelState.EMPTY, null, null, null, null, 0, false);
    }
}
