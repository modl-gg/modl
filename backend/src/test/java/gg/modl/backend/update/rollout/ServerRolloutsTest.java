package gg.modl.backend.update.rollout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.update.install.UpdateAudit;
import gg.modl.backend.support.TestCredentials;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.maintenance.MaintenanceConflicts;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.maintenance.TestMaintenance;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.connection.KnownServer;
import gg.modl.backend.server.connection.KnownServer.Contact;
import gg.modl.backend.server.connection.KnownServers;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.backend.update.check.ReleaseEnvelopes;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.backend.update.install.InstallProblem;
import gg.modl.backend.update.install.InstallStage;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.TestReleases;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerRolloutsTest {
    private static final String OWNER = "owner@example.com";
    private static final Instant START = Instant.parse("2026-12-20T10:00:00Z");
    private static final ReleaseVersion RUNNING = ReleaseVersion.parse("3.0.0");
    private static final ReleaseVersion NEXT = ReleaseVersion.parse("3.1.0");

    @TempDir
    Path data;

    private final MutableClock clock = new MutableClock(START);
    private final TestReleases signer = TestReleases.create();
    private final RememberedInstanceState repository = new RememberedInstanceState();
    private final KnownServers knownServers = mock(KnownServers.class);
    private final List<String> audit = new ArrayList<>();
    private ScriptedInstaller installer = new ScriptedInstaller();
    private MaintenanceOperations maintenance = TestMaintenance.none();
    private PluginTargets targets = targetsOf(RUNNING);
    private RolloutLease lease = new RolloutLease(maintenance);
    private ServerRollouts rollouts;

    @BeforeEach
    void startThePanel() {
        servers();
        rollouts = settled(jar(), RUNNING);
    }

    @Test
    void withoutARolloutTheServersFollowThePanel() {
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 0));
        assertThat(rollouts.progress()).isEmpty();
    }

    @Test
    void theServersPrepareFirstAndInstallOnceEveryOneIsReady() {
        servers(core("proxy", null), member("lobby", null));

        rollouts.start(release("3.1.0"), OWNER);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, false, 1));
        assertThat(audit).containsExactly(OWNER
            + ": Update of this modl server and its Minecraft servers from modl 3.0.0 to 3.1.0 started");

        rollouts.followWhenRunning();
        installer.downloaded();
        servers(core("proxy", PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.DOWNLOADING));
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isFalse();

        servers(core("proxy", PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.RESTART));
        rollouts.followWhenRunning();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, true, 1));
        assertThat(installer.installed).isEmpty();
    }

    @Test
    void aReportForAnotherVersionPreparesNothing() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        installer.downloaded();

        servers(server("proxy", "3.0.0", ServerRole.SERVER_ROLE_CORE, Contact.HUB, false,
            PluginUpdateReport.of(PluginUpdateStatus.READY, ReleaseVersion.parse("3.0.5"))));
        rollouts.followWhenRunning();

        assertThat(targets.current().install()).isFalse();
    }

    @Test
    void theJarPanelWaitsForItsOwnDownload() {
        servers(core("proxy", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        rollouts.followWhenRunning();
        assertThat(installer.preparations).hasSize(1);
        assertThat(targets.current().install()).isFalse();

        installer.downloaded();
        rollouts.followWhenRunning();

        assertThat(targets.current().install()).isTrue();
    }

    @Test
    void aFailedDownloadIsShownAndTriedAgainLater() {
        servers(core("proxy", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        installer.downloadFailed();
        rollouts.followWhenRunning();
        assertThat(installer.preparations).hasSize(1);
        assertThat(rollouts.installState().stage()).isEqualTo(InstallStage.FAILED);
        assertThat(rollouts.installState().targetVersion()).isEqualTo("3.1.0");
        assertThat(rollouts.progress()).isPresent();

        clock.advance(PanelUpdate.RETRY_AFTER_FAILURE);
        rollouts.followWhenRunning();
        assertThat(installer.preparations).hasSize(2);

        installer.downloadFailed();
        rollouts.retry(OWNER);
        rollouts.followWhenRunning();
        assertThat(installer.preparations).hasSize(3);
    }

    @Test
    void aJarPanelInstallsWhenACoreOfTheNewVersionWaitsForIt() {
        restartingWith(core("proxy", PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.READY));

        servers(core("proxy", PluginUpdateStatus.RESTART), refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER));
        rollouts.followWhenRunning();
        servers(refused("proxy", "3.2.0", ServerRole.SERVER_ROLE_CORE));
        rollouts.followWhenRunning();
        servers(refused("proxy", "3.1.0", ServerRole.SERVER_ROLE_UNSPECIFIED), core("other", PluginUpdateStatus.READY));
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();

        servers(refused("proxy", "3.1.0", ServerRole.SERVER_ROLE_CORE), core("other", PluginUpdateStatus.READY));
        rollouts.followWhenRunning();
        rollouts.followWhenRunning();
        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void aConflictWaitsAndAFailedInstallWaitsLonger() {
        restartingWith(core("proxy", PluginUpdateStatus.READY));
        servers(refused("proxy", "3.1.0", ServerRole.SERVER_ROLE_CORE));
        installer.conflicts = true;
        rollouts.followWhenRunning();
        installer.conflicts = false;
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();
        clock.advance(PanelUpdate.RETRY_AFTER_CONFLICT);
        rollouts.followWhenRunning();
        assertThat(installer.installed).hasSize(1);

        installer.failed(InstallProblem.DISK_SPACE);
        rollouts.followWhenRunning();
        clock.advance(PanelUpdate.RETRY_AFTER_FAILURE.minusSeconds(1));
        rollouts.followWhenRunning();
        assertThat(installer.installed).hasSize(1);
        assertThat(rollouts.progress()).isPresent();
        clock.advance(Duration.ofSeconds(1));
        rollouts.followWhenRunning();
        assertThat(installer.installed).hasSize(2);

        installer.failed(InstallProblem.DISK_SPACE);
        rollouts.followWhenRunning();
        rollouts.retry(OWNER);
        rollouts.followWhenRunning();
        assertThat(installer.installed).hasSize(3);
    }

    @Test
    void aJarPanelInstallsAtOnceOnlyWhenItKnowsNoServer() {
        rollouts.start(release("3.1.0"), OWNER);

        assertThat(installer.installed).containsExactly("3.1.0 for " + OWNER);
        assertThat(rollouts.progress()).isEmpty();
    }

    @Test
    void knownMembersPrepareFirstWhileTheProxyIsOffAndThePanelFollowsTheFirstOneThatRestarts() {
        servers(member("lobby", null), member("survival", null));
        rollouts.start(release("3.1.0"), OWNER);
        assertThat(installer.installed).isEmpty();
        rollouts.followWhenRunning();
        installer.downloaded();
        servers(member("lobby", PluginUpdateStatus.READY), member("survival", PluginUpdateStatus.READY));
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isTrue();

        servers(member("lobby", PluginUpdateStatus.RESTART), member("survival", PluginUpdateStatus.RESTART));
        rollouts.followWhenRunning();
        servers(gone("lobby"), member("survival", PluginUpdateStatus.RESTART));
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();

        servers(refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER), member("survival", PluginUpdateStatus.RESTART));
        rollouts.followWhenRunning();
        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void aPanelThatRestartedDuringTheRolloutWaitsForItsProxyBeforeItFollowsAMember() {
        restartingWith(core("proxy", PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.READY));
        rollouts = started(jar(), RUNNING);
        servers(refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER));
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();

        clock.advance(CurrentRollout.SETTLE_TIME);
        rollouts.followWhenRunning();
        assertThat(installer.installed).hasSize(1);
    }

    @Test
    void aServerThatNeverComesBackDoesNotHoldThePanelForEver() {
        restartingWith(core("proxy", PluginUpdateStatus.READY));
        servers(server("proxy", "3.0.0", ServerRole.SERVER_ROLE_CORE, Contact.GONE, false, null));
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();

        servers();
        rollouts.followWhenRunning();
        assertThat(installer.installed).hasSize(1);
    }

    @Test
    void aPanelThatJustStartedNeverConcludesThatItHasNoServers() {
        rollouts = started(jar(), RUNNING);

        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        installer.downloaded();
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();
        assertThat(targets.current().install()).isFalse();

        clock.advance(CurrentRollout.SETTLE_TIME);
        rollouts.followWhenRunning();
        rollouts.followWhenRunning();
        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void aLateServerIsWaitedForAndAServerThatIsGoneIsNot() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        installer.downloaded();

        servers(core("proxy", PluginUpdateStatus.READY), member("late", null));
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isFalse();
        servers(core("proxy", PluginUpdateStatus.READY), gone("late"));
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isFalse();

        servers(core("proxy", PluginUpdateStatus.READY));
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isTrue();
    }

    @Test
    void everyProxyIsWaitedFor() {
        servers(core("eu", PluginUpdateStatus.READY), core("us", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        installer.downloaded();
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isFalse();

        servers(core("eu", PluginUpdateStatus.READY), core("us", PluginUpdateStatus.READY));
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isTrue();
    }

    @Test
    void aServerWithTheNewVersionPutThereByHandCountsAsReady() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        installer.downloaded();

        servers(refused("proxy", "3.1.2", ServerRole.SERVER_ROLE_CORE));
        rollouts.followWhenRunning();
        rollouts.followWhenRunning();

        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void anEmbeddedPanelNeedsItsOwnServerAndNeverInstallsItself() {
        rollouts = settled(embedded(), RUNNING);
        servers(member("lobby", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, false, 1));

        servers(host(PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.READY));
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isTrue();

        servers(host(PluginUpdateStatus.RESTART), refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER));
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();
        assertThat(installer.preparations).isEmpty();
    }

    @Test
    void anEmbeddedPanelWhosePluginDidNotStartEndsTheRollout() {
        rollouts = settled(embedded(), RUNNING);
        servers(host(PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();

        rollouts = settled(embedded(), RUNNING);
        servers(server("proxy", "3.0.0", ServerRole.SERVER_ROLE_CORE, Contact.HUB, true,
            PluginUpdateReport.failed(NEXT, PluginUpdateProblem.START_FAILED)));
        rollouts.followWhenRunning();

        assertThat(rollouts.progress()).isEmpty();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 1));
        assertThat(audit.getLast()).isEqualTo("null: Update of this modl server and its Minecraft servers to modl 3.1.0 ended:"
            + " the update failed and was rolled back");
    }

    @Test
    void theOwnerContinuesWithoutTheServersThatAreNotReady() {
        servers(core("proxy", null), member("lobby", PluginUpdateStatus.OTHER), member("ready", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();

        rollouts.continueWithoutWaiting(OWNER);
        rollouts.continueWithoutWaiting(OWNER);

        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, true, 1));
        assertThat(audit).hasSize(2).last().isEqualTo(OWNER + ": Continued the update to modl 3.1.0 without waiting for proxy, lobby");
    }

    @Test
    void aContinuedPanelFollowsTheMembersWhenTheProxyIsLeftOut() {
        continuedWithout(core("proxy", null), member("lobby", PluginUpdateStatus.READY));
        assertThat(installer.installed).isEmpty();
        servers(core("proxy", null), gone("lobby"));
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();

        servers(core("proxy", null), refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER), member("survival", PluginUpdateStatus.RESTART));
        rollouts.followWhenRunning();

        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void aContinuedPanelStillWaitsForAProxyThatCanCome() {
        continuedWithout(core("proxy", null), member("lobby", PluginUpdateStatus.READY));
        KnownServer lobby = refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER);

        servers(goneCore("proxy"), lobby);
        rollouts.followWhenRunning();
        servers(core("proxy", PluginUpdateStatus.RESTART), lobby);
        rollouts.followWhenRunning();
        servers(core("eu", null), core("us", PluginUpdateStatus.READY), lobby);
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();

        servers(lobby);
        rollouts.followWhenRunning();
        assertThat(installer.installed).hasSize(1);
    }

    @Test
    void aSoleServerThatIsLeftOutDoesNotHoldThePanel() {
        continuedWithout(core("survival", PluginUpdateStatus.BLOCKED));

        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void withoutTheOwnersContinueAStuckProxyKeepsThePanelOnItsVersion() {
        KnownServer lobby = refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER);
        restartingWith(core("proxy", PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.READY));

        for (KnownServer proxy : List.of(core("proxy", PluginUpdateStatus.BLOCKED), core("proxy", null), goneCore("proxy"),
            core("proxy", PluginUpdateStatus.RESTART))) {
            servers(proxy, lobby);
            rollouts.followWhenRunning();
            servers(proxy);
            rollouts.followWhenRunning();
        }

        assertThat(installer.installed).isEmpty();
        assertThat(rollouts.progress()).hasValueSatisfying(progress -> assertThat(progress.rollout().continued()).isFalse());
    }

    @Test
    void theOwnerContinuesWithoutAProxyThatGotStuckAfterItWasReady() {
        restartingWith(core("proxy", PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.READY));
        servers(core("proxy", PluginUpdateStatus.BLOCKED), refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER));
        rollouts.followWhenRunning();
        assertThat(installer.installed).isEmpty();

        rollouts.continueWithoutWaiting(OWNER);
        rollouts.continueWithoutWaiting(OWNER);
        assertThat(rollouts.progress()).hasValueSatisfying(progress -> assertThat(progress.rollout().continued()).isTrue());
        assertThat(audit).hasSize(2).last().isEqualTo(OWNER + ": Continued the update to modl 3.1.0 without waiting for proxy");
        rollouts.followWhenRunning();

        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void theOwnersContinueOutlivesARestartOfThePanel() {
        restartingWith(core("proxy", PluginUpdateStatus.READY), member("lobby", PluginUpdateStatus.READY));
        servers(core("proxy", PluginUpdateStatus.BLOCKED), member("lobby", PluginUpdateStatus.READY));
        rollouts.continueWithoutWaiting(OWNER);

        restartPanel(RUNNING);
        servers(core("proxy", PluginUpdateStatus.BLOCKED), refused("lobby", "3.1.0", ServerRole.SERVER_ROLE_MEMBER));
        rollouts.onInstanceCommitted();
        assertThat(installer.installed).isEmpty();

        clock.advance(CurrentRollout.SETTLE_TIME);
        rollouts.followWhenRunning();
        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void aFailedMoveToRestartingReleasesTheLease() {
        servers(core("proxy", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();
        repository.fail(true);

        assertThatThrownBy(rollouts::followWhenRunning).isInstanceOf(IllegalStateException.class);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();
        assertThatThrownBy(() -> rollouts.continueWithoutWaiting(OWNER)).isInstanceOf(IllegalStateException.class);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();
        assertThat(targets.current().install()).isFalse();

        repository.fail(false);
        rollouts.followWhenRunning();
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();
        repository.fail(true);
        assertThatThrownBy(() -> rollouts.continueWithoutWaiting(OWNER)).isInstanceOf(IllegalStateException.class);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();
    }

    @Test
    void aReleaseThatCannotBeCheckedKeepsTheStoredTargetAndTheLease() throws Exception {
        restartingWith(core("proxy", PluginUpdateStatus.READY));
        Path revoked = damagedRevokedKeys();

        maintenance = TestMaintenance.none();
        restartPanel(RUNNING);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, true, 1));
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();
        rollouts.onInstanceCommitted();
        clock.advance(CurrentRollout.SETTLE_TIME);
        servers(refused("proxy", "3.1.0", ServerRole.SERVER_ROLE_CORE));
        rollouts.followWhenRunning();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, true, 1));
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();
        assertThat(rollouts.progress()).hasValueSatisfying(progress -> assertThat(progress.panelReady()).isFalse());
        assertConflict(() -> rollouts.continueWithoutWaiting(OWNER), UpdateErrors.PANEL_NOT_READY);
        assertThat(installer.installed).isEmpty();

        Files.delete(revoked);
        rollouts.followWhenRunning();
        assertThat(installer.installed).containsExactly("3.1.0 for null");
    }

    @Test
    void aPreparingReleaseThatCannotBeCheckedStaysInItsPhase() throws Exception {
        servers(core("proxy", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        damagedRevokedKeys();
        rollouts = settled(jar(), RUNNING);
        rollouts.followWhenRunning();

        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, false, 1));
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();
        assertThat(installer.preparations).isEmpty();
    }

    @Test
    void cancelEndsARolloutWhoseReleaseCannotBeChecked() throws Exception {
        restartingWith(core("proxy", PluginUpdateStatus.READY));
        damagedRevokedKeys();
        maintenance = TestMaintenance.none();
        rollouts = settled(jar(), RUNNING);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();

        rollouts.cancel(OWNER);

        assertThat(repository.find().orElseThrow().rollout()).isNull();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 1));
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();
    }

    @Test
    void theOwnerCannotLeaveTheJarPanelBehind() {
        servers(core("proxy", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        assertThat(rollouts.progress()).hasValueSatisfying(progress -> assertThat(progress.panelReady()).isFalse());
        assertConflict(() -> rollouts.continueWithoutWaiting(OWNER), UpdateErrors.PANEL_NOT_READY);
        installer.downloadFailed();
        assertConflict(() -> rollouts.continueWithoutWaiting(OWNER), UpdateErrors.PANEL_NOT_READY);
        assertThat(targets.current().install()).isFalse();

        clock.advance(PanelUpdate.RETRY_AFTER_FAILURE);
        panelDownloads();
        assertThat(rollouts.progress()).hasValueSatisfying(progress -> assertThat(progress.panelReady()).isTrue());
        rollouts.continueWithoutWaiting(OWNER);
        assertThat(targets.current().install()).isTrue();
    }

    @Test
    void theOwnerCannotLeaveTheServerThatRunsTheEmbeddedPanelBehind() {
        rollouts = settled(embedded(), RUNNING);
        servers(host(PluginUpdateStatus.DOWNLOADING), member("lobby", null));
        rollouts.start(release("3.1.0"), OWNER);
        assertConflict(() -> rollouts.continueWithoutWaiting(OWNER), UpdateErrors.PANEL_NOT_READY);

        servers(host(PluginUpdateStatus.READY), member("lobby", null));
        assertThat(rollouts.progress()).hasValueSatisfying(progress -> assertThat(progress.panelReady()).isTrue());
        rollouts.continueWithoutWaiting(OWNER);
        assertThat(targets.current().install()).isTrue();
    }

    @Test
    void theServersDoNotRestartDuringAnotherLongOperation() {
        AtomicBoolean importing = new AtomicBoolean();
        maintenance = TestMaintenance.with(TestMaintenance.activity(MaintenanceKind.PLUGIN_IMPORT, importing::get));
        rollouts = settled(jar(), RUNNING);
        servers(core("proxy", PluginUpdateStatus.READY));
        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();
        importing.set(true);

        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isFalse();
        assertConflict(() -> rollouts.continueWithoutWaiting(OWNER), MaintenanceConflicts.UPDATE_IMPORT_RUNNING);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();

        importing.set(false);
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isTrue();
    }

    @Test
    void noOtherLongOperationStartsWhileTheServersRestart() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();
        panelDownloads();
        rollouts.continueWithoutWaiting(OWNER);
        assertConflict(() -> maintenance.acquire(MaintenanceKind.PLUGIN_IMPORT), MaintenanceConflicts.IMPORT_UPDATE_INSTALLING);
        assertConflict(() -> maintenance.acquire(MaintenanceKind.DATABASE_MOVE), MaintenanceConflicts.DATABASE_UPDATE_INSTALLING);
        maintenance.requireNoConflict(MaintenanceKind.UPDATE);

        maintenance = TestMaintenance.none();
        restartPanel(RUNNING);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();
        lease.release();
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();

        rollouts.onInstanceCommitted();
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();
        rollouts.cancel(OWNER);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();
    }

    @Test
    void aNewerVersionOrTheEndOfTheRolloutReleasesTheLease() {
        restartingWith(core("proxy", PluginUpdateStatus.READY));
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isTrue();
        rollouts.start(release("3.2.0"), OWNER);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();

        rollouts.cancel(OWNER);
        restartingWith(core("proxy", PluginUpdateStatus.READY));
        rollouts.installPanelOnly(release("3.0.1"), OWNER);
        assertThat(maintenance.active(MaintenanceKind.SERVER_ROLLOUT)).isFalse();
    }

    @Test
    void aFailureFileThatCannotBeReadHidesNoRollout() throws Exception {
        Path failure = new UpdateFiles(data).lastFailureFile();
        Files.createDirectories(failure.getParent());
        Files.writeString(failure, "not json");
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts = settled(jar(), RUNNING);

        assertThat(rollouts.progress()).isPresent();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, false, 1));
        rollouts.cancel(OWNER);
        assertThat(repository.find().orElseThrow().rollout()).isNull();
    }

    @Test
    void cancelEndsAStoredRolloutThatIsNotShown() {
        repository.startRollout("3.1.0", "{}", START);

        rollouts.cancel(OWNER);

        assertThat(repository.find().orElseThrow().rollout()).isNull();
    }

    @Test
    void theAuditNamesOnlyTheFirstServersLeftOut() {
        servers(IntStream.range(0, ServerNames.NAMED + 3).mapToObj(index -> core("s" + index, null)).toArray(KnownServer[]::new));
        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();

        rollouts.continueWithoutWaiting(OWNER);

        assertThat(audit.getLast()).endsWith("s8, s9, and 3 more");
    }

    @Test
    void cancelReturnsToThePanelsVersionInBothPhases() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.cancel(OWNER);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 1));
        assertThat(audit.getLast()).isEqualTo(OWNER
            + ": Cancelled the update of this modl server and its Minecraft servers to modl 3.1.0");

        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();
        rollouts.continueWithoutWaiting(OWNER);
        rollouts.cancel(OWNER);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 2));
        assertThat(rollouts.progress()).isEmpty();
    }

    @Test
    void cancelIsRefusedOnceThePanelInstalls() {
        restartingWith(core("proxy", PluginUpdateStatus.READY));
        servers(refused("proxy", "3.1.0", ServerRole.SERVER_ROLE_CORE));
        rollouts.followWhenRunning();

        assertConflict(() -> rollouts.cancel(OWNER), UpdateErrors.IN_PROGRESS);
        assertThat(rollouts.progress()).isPresent();
    }

    @Test
    void cancelAndContinueNeedARollout() {
        assertConflict(() -> rollouts.cancel(OWNER), UpdateErrors.ROLLOUT_NOT_RUNNING);
        assertConflict(() -> rollouts.continueWithoutWaiting(OWNER), UpdateErrors.ROLLOUT_NOT_RUNNING);
    }

    @Test
    void tryAgainRaisesTheAttemptWithAndWithoutARollout() {
        rollouts.retry(OWNER);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 1));

        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.retry(OWNER);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, false, 3));
        assertThat(audit.getLast()).isEqualTo(OWNER + ": Asked the Minecraft servers to try the update to modl 3.1.0 again");
    }

    @Test
    void theSameVersionChangesNothingAndANewerOneReplacesTheRollout() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();
        rollouts.continueWithoutWaiting(OWNER);

        rollouts.start(release("3.1.0"), OWNER);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, true, 1));
        assertThat(audit).hasSize(2);

        rollouts.start(release("3.2.0"), OWNER);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(ReleaseVersion.parse("3.2.0"), false, 2));
    }

    @Test
    void aPatchOfThePanelsOwnLineReplacesTheRollout() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);

        rollouts.installPanelOnly(release("3.0.1"), OWNER);

        assertThat(installer.installed).containsExactly("3.0.1 for " + OWNER);
        assertThat(rollouts.progress()).isEmpty();
        assertThat(targets.current().version()).isEqualTo(RUNNING);
    }

    @Test
    void aRolloutIsRefusedDuringAnotherLongOperation() {
        maintenance = TestMaintenance.with(TestMaintenance.activity(MaintenanceKind.PLUGIN_IMPORT, () -> true));
        rollouts = settled(jar(), RUNNING);
        servers(core("proxy", null));

        assertConflict(() -> rollouts.start(release("3.1.0"), OWNER), MaintenanceConflicts.UPDATE_IMPORT_RUNNING);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 0));
    }

    @Test
    void aRestartKeepsThePhaseAndTheAttemptEvenBeforeTheStartCommitted() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        restartPanel(RUNNING);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, false, 1));

        rollouts.onInstanceCommitted();
        panelDownloads();
        rollouts.continueWithoutWaiting(OWNER);
        restartPanel(RUNNING);
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(NEXT, true, 1));
    }

    @Test
    void aRolloutEndsOnceThePanelRunsItsLine() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();
        rollouts.continueWithoutWaiting(OWNER);

        restartPanel(ReleaseVersion.parse("3.1.1"));
        assertThat(repository.find().orElseThrow().rollout()).isNotNull();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(ReleaseVersion.parse("3.1.1"), true, 1));
        rollouts.onInstanceCommitted();

        assertThat(repository.find().orElseThrow().rollout()).isNull();
        assertThat(audit.getLast()).endsWith("ended: this modl server runs it");
    }

    @Test
    void aRolloutThatIsNoLongerNewerOrPossibleEnds() {
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        restartPanel(ReleaseVersion.parse("3.2.0"));
        rollouts.onInstanceCommitted();
        assertThat(audit.getLast()).endsWith("ended: it is not newer than this modl server");

        rollouts = settled(jar(), RUNNING);
        rollouts.start(release("3.1.0"), OWNER);
        rollouts = started(new DeploymentProfile.Docker(), RUNNING);
        assertThat(rollouts.progress()).isEmpty();
        assertThat(audit.getLast()).endsWith("ended: this installation cannot update together with its servers");
    }

    @Test
    void aPanelUpdateThatRolledBackEndsTheRolloutButAnEarlierFailureDoesNot() throws Exception {
        UpdateFiles files = new UpdateFiles(data);
        fail(files, START.minusSeconds(60));
        servers(core("proxy", null));
        rollouts.start(release("3.1.0"), OWNER);
        rollouts = settled(jar(), RUNNING);
        assertThat(rollouts.progress()).isPresent();

        fail(files, clock.instant());
        rollouts = settled(jar(), RUNNING);

        assertThat(rollouts.progress()).isEmpty();
        assertThat(targets.current()).isEqualTo(new PluginUpdateTarget(RUNNING, true, 1));
        assertThat(audit.getLast()).endsWith("ended: the update failed and was rolled back");
    }

    @Test
    void aStoredReleaseThatNoLongerVerifiesEndsTheRollout() {
        repository.startRollout("3.1.0", "{}", START);

        rollouts = settled(jar(), RUNNING);

        assertThat(rollouts.progress()).isEmpty();
        assertThat(repository.find().orElseThrow().rollout()).isNull();
        assertThat(audit.getLast()).endsWith("ended: its release file no longer verifies");
    }

    private void restartingWith(KnownServer... prepared) {
        servers(prepared);
        rollouts.start(release("3.1.0"), OWNER);
        rollouts.followWhenRunning();
        installer.downloaded();
        rollouts.followWhenRunning();
        assertThat(targets.current().install()).isTrue();
    }

    private void continuedWithout(KnownServer... known) {
        servers(known);
        rollouts.start(release("3.1.0"), OWNER);
        panelDownloads();
        rollouts.continueWithoutWaiting(OWNER);
        rollouts.followWhenRunning();
    }

    private Path damagedRevokedKeys() throws Exception {
        Path revoked = new UpdateFiles(data).lastFailureFile().resolveSibling("revoked-keys.json");
        Files.createDirectories(revoked.getParent());
        return Files.writeString(revoked, "not json");
    }

    private void panelDownloads() {
        rollouts.followWhenRunning();
        installer.downloaded();
    }

    private void restartPanel(ReleaseVersion version) {
        installer = new ScriptedInstaller();
        rollouts = panel(jar(), version);
        rollouts.afterSingletonsInstantiated();
    }

    private ServerRollouts settled(DeploymentProfile profile, ReleaseVersion version) {
        ServerRollouts started = started(profile, version);
        clock.advance(CurrentRollout.SETTLE_TIME);
        return started;
    }

    private ServerRollouts started(DeploymentProfile profile, ReleaseVersion version) {
        ServerRollouts started = panel(profile, version);
        started.afterSingletonsInstantiated();
        started.onInstanceCommitted();
        return started;
    }

    private ServerRollouts panel(DeploymentProfile profile, ReleaseVersion version) {
        ReleaseBuild build = ReleaseBuild.of(version, RUNNING);
        UpdateFiles files = new UpdateFiles(data);
        ReleaseEnvelopes envelopes = new ReleaseEnvelopes(ReleaseTrust.of(signer.keys(), files));
        ScheduledDatabaseJobs jobs = mock(ScheduledDatabaseJobs.class);
        when(jobs.run(anyString(), any())).thenAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return true;
        });
        targets = targetsOf(version);
        UpdateAudit audited = (description, requestedBy) -> audit.add(requestedBy + ": " + description);
        lease = new RolloutLease(maintenance);
        CurrentRollout current = new CurrentRollout(repository, new ImmediateUnitOfWork(), new StoredRollouts(envelopes, files, build, profile),
            lease, targets, audited, mock(RealtimeEventPublisher.class), mock(InstanceContext.class), build, clock);
        return new ServerRollouts(current, repository, knownServers, new PanelUpdate(installer, profile, clock), installer, maintenance,
            lease, targets, audited, jobs, build, clock);
    }

    private static PluginTargets targetsOf(ReleaseVersion version) {
        return new PluginTargets(ReleaseBuild.of(version, RUNNING), event -> {
        });
    }

    private void fail(UpdateFiles files, Instant at) throws Exception {
        UpdateTransaction failed = UpdateTransaction.builder("failed", TransactionKind.JAR, RUNNING, NEXT, at).build();
        files.writeLastFailure(FailedUpdate.of(failed, at, false));
    }

    private void servers(KnownServer... servers) {
        when(knownServers.current()).thenReturn(List.of(servers));
    }

    private static KnownServer core(String name, @Nullable PluginUpdateStatus status) {
        return server(name, "3.0.0", ServerRole.SERVER_ROLE_CORE, Contact.HUB, false, report(status));
    }

    private static KnownServer host(PluginUpdateStatus status) {
        return server("proxy", "3.0.0", ServerRole.SERVER_ROLE_CORE, Contact.HUB, true, report(status));
    }

    private static KnownServer member(String name, @Nullable PluginUpdateStatus status) {
        return server(name, "3.0.0", ServerRole.SERVER_ROLE_MEMBER, Contact.HUB, false, report(status));
    }

    private static KnownServer goneCore(String name) {
        return server(name, "3.0.0", ServerRole.SERVER_ROLE_CORE, Contact.GONE, false, null);
    }

    private static KnownServer gone(String name) {
        return server(name, "3.0.0", ServerRole.SERVER_ROLE_MEMBER, Contact.GONE, false, null);
    }

    private static KnownServer refused(String name, String version, ServerRole role) {
        return server(name, version, role, Contact.REFUSED, false, null);
    }

    private static KnownServer server(String name, String version, ServerRole role, Contact contact, boolean hostsThePanel,
                                      @Nullable PluginUpdateReport report) {
        return new KnownServer(name, name, "PAPER", version, role, credential(name, role, hostsThePanel), contact, report, START, START);
    }

    private static MinecraftCredential credential(String name, ServerRole role, boolean hostsThePanel) {
        if (role == ServerRole.SERVER_ROLE_MEMBER) {
            return TestCredentials.member(name);
        }
        return hostsThePanel ? MinecraftCredential.internalKey() : MinecraftCredential.instanceKey();
    }

    private static @Nullable PluginUpdateReport report(@Nullable PluginUpdateStatus status) {
        return status == null ? null : PluginUpdateReport.of(status, NEXT);
    }

    private SignedRelease release(String version) {
        try {
            return SignedRelease.verify(signer.envelope(TestReleases.manifest(version)), signer.keys());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private DeploymentProfile jar() {
        return new DeploymentProfile.SupervisedJar(LauncherProtocol.parse("version=3.0.0;capabilities=restart,update;keys="
            + signer.keyId()));
    }

    private DeploymentProfile embedded() {
        return new DeploymentProfile.Embedded(EmbeddedHostContract.Inputs.builder(Map.of(), (level, message) -> {
        }, budget -> {
        }, RUNNING, List.of(signer.keyId())).updates(version -> CompletableFuture.completedFuture(null), () -> {
        }).build());
    }

    private static void assertConflict(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ConflictException.class,
            refused -> assertThat(refused.getMachineCode()).isEqualTo(code));
    }
}
