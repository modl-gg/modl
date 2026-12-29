package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.check.DockerCommands;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.update.TestReleases;
import gg.modl.update.release.ReleaseManifestWriter;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.release.UpdateEligibility;
import gg.modl.update.release.UpdateEligibility.Reason;
import gg.modl.update.version.ReleaseVersion;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UpdatePlannerTest {
    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));
    private static final int JAVA = 21;

    private final TestReleases signer = TestReleases.create();

    @Test
    void anUnsupportedUpgradePathComesBeforeEveryHostReasonEvenOnDocker() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.2.0").minUpgradeFrom(ReleaseVersion.parse("3.1.0")));

        UpdateEligibility installability = planner(new DeploymentProfile.Docker()).installability(release);

        assertThat(installability.reason()).isEqualTo(Reason.UPGRADE_PATH_UNSUPPORTED);
        assertThat(installability.requiredVersion()).isEqualTo(ReleaseVersion.parse("3.1.0"));
        assertThat(planner(new DeploymentProfile.Docker()).howToUpdate(release))
            .isEqualTo("Install modl 3.1.0 first, start it once, then this version.");
    }

    @Test
    void dockerPullsThePinnedImage() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.1"));
        UpdatePlanner planner = planner(new DeploymentProfile.Docker());

        assertThat(planner.installability(release).reason()).isEqualTo(Reason.DOCKER_PULL);
        assertThat(planner.howToUpdate(release)).isEqualTo(DockerCommands.howToUpdate(release));
    }

    @Test
    void anUnmanagedStartIsToldToReplaceModlAndNeverToUseThePanel() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.1"));
        UpdatePlanner planner = planner(new DeploymentProfile.Unmanaged());

        assertThat(planner.installability(release).reason()).isEqualTo(Reason.UNMANAGED);
        assertThat(planner.howToUpdate(release)).doesNotContain("Panel");
    }

    @Test
    void aSupervisedJarInstallsAReleaseSignedByAKeyItsLauncherKnows() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.1.0"));

        assertThat(planner(TestProfiles.jar("3.0.0", Set.of(signer.keyId()))).installability(release).reason())
            .isEqualTo(Reason.AVAILABLE);
        assertThat(planner(TestProfiles.jar("3.0.0", Set.of("0123456789abcdef"))).installability(release).reason())
            .isEqualTo(Reason.SIGNING_KEY_UNKNOWN_TO_HOST);
    }

    @Test
    void aLauncherBelowTheReleasesMinimumMustBeReplacedByHand() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.1.0").minLauncherVersion(ReleaseVersion.parse("3.0.5")));
        UpdatePlanner planner = planner(TestProfiles.jar("3.0.0", Set.of(signer.keyId())));

        UpdateEligibility installability = planner.installability(release);

        assertThat(installability.reason()).isEqualTo(Reason.LAUNCHER_TOO_OLD);
        assertThat(installability.requiredVersion()).isEqualTo(ReleaseVersion.parse("3.0.5"));
        assertThat(planner.howToUpdate(release)).contains("3.0.5").doesNotContain("Panel");
    }

    @Test
    void aBuiltInPanelInstallsOnlyPatchesOfItsPluginsLine() throws Exception {
        DeploymentProfile plugin = TestProfiles.embedded("3.0.0", Set.of(signer.keyId()), () -> {
        });

        assertThat(planner(plugin).installability(release(TestReleases.manifest("3.0.1"))).reason()).isEqualTo(Reason.AVAILABLE);
        assertThat(planner(plugin).installability(release(TestReleases.manifest("3.1.0"))).reason())
            .isEqualTo(Reason.PLUGIN_JAR_REQUIRED);
    }

    @Test
    void anotherLineIsInstalledTogetherWithTheServersWhereverThePanelUpdatesItself() throws Exception {
        SignedRelease patch = release(TestReleases.manifest("3.0.1"));
        SignedRelease nextLine = release(TestReleases.manifest("3.1.0"));
        UpdatePlanner jar = planner(TestProfiles.jar("3.0.0", Set.of(signer.keyId())));
        UpdatePlanner plugin = planner(TestProfiles.embedded("3.0.0", Set.of(signer.keyId()), () -> {
        }));

        for (UpdatePlanner planner : List.of(jar, plugin)) {
            assertThat(planner.installsUpdates()).isTrue();
            assertThat(planner.route(patch)).isEqualTo(UpdateRoute.PANEL);
            assertThat(planner.route(nextLine)).isEqualTo(UpdateRoute.WITH_SERVERS);
            assertThat(planner.howToUpdate(nextLine)).isEqualTo("Update in Panel > Settings > System > Updates.");
        }
        assertThat(planner(new DeploymentProfile.Docker()).route(nextLine)).isEqualTo(UpdateRoute.NOT_HERE);
        assertThat(planner(new DeploymentProfile.Unmanaged()).route(nextLine)).isEqualTo(UpdateRoute.NOT_HERE);
        assertThat(planner(new DeploymentProfile.Docker()).installsUpdates()).isFalse();
    }

    @Test
    void everyOtherRefusalWinsOverTheRouteWithTheServers() throws Exception {
        UpdatePlanner jar = planner(TestProfiles.jar("3.0.0", Set.of(signer.keyId())));
        UpdatePlanner plugin = planner(TestProfiles.embedded("3.0.0", Set.of(signer.keyId()), () -> {
        }));

        assertThat(jar.route(release(TestReleases.manifest("3.1.0").minJava(JAVA + 4)))).isEqualTo(UpdateRoute.NOT_HERE);
        assertThat(plugin.route(release(TestReleases.manifest("3.2.0").minUpgradeFrom(ReleaseVersion.parse("3.1.0")))))
            .isEqualTo(UpdateRoute.NOT_HERE);
    }

    @Test
    void anOldJavaIsNamed() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.1").minJava(JAVA + 4));
        UpdatePlanner planner = new UpdatePlanner(TestProfiles.jar("3.0.0", Set.of(signer.keyId())), BUILD, () -> JAVA);

        UpdateEligibility installability = planner.installability(release);

        assertThat(installability.reason()).isEqualTo(Reason.JAVA_TOO_OLD);
        assertThat(planner.howToUpdate(release)).contains("Java " + (JAVA + 4));
    }

    @Test
    void anotherMinorVersionNeedsAnotherPlugin() throws Exception {
        UpdatePlanner planner = planner(new DeploymentProfile.Unmanaged());

        assertThat(planner.requiresPluginUpdate(release(TestReleases.manifest("3.1.0")))).isTrue();
        assertThat(planner.requiresPluginUpdate(release(TestReleases.manifest("3.0.4")))).isFalse();
    }

    private UpdatePlanner planner(DeploymentProfile profile) {
        return new UpdatePlanner(profile, BUILD, () -> JAVA);
    }

    private SignedRelease release(ReleaseManifestWriter manifest) throws ReleaseVerificationException {
        return SignedRelease.verify(signer.envelope(manifest), signer.keys());
    }
}
