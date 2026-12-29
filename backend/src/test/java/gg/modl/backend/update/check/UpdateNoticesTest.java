package gg.modl.backend.update.check;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.update.TestReleases;
import gg.modl.update.release.ReleaseManifestWriter;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.Test;

class UpdateNoticesTest {
    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));

    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final TestReleases signer = TestReleases.create();

    @Test
    void anUnsupportedUpgradePathNamesTheVersionToInstallFirstEvenOnDocker() throws Exception {
        notices(new DeploymentProfile.Docker()).releaseAvailable(release(TestReleases.manifest("3.2.0")
            .minUpgradeFrom(ReleaseVersion.parse("3.1.0"))));

        verify(notice).publish(anyString(), any(), any(), eq("Install modl 3.1.0 first, start it once, then this version."));
    }

    @Test
    void aSupportedDockerUpgradePinsTheImage() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.1"));

        notices(new DeploymentProfile.Docker()).releaseAvailable(release);

        verify(notice).publish(anyString(), any(), any(), eq(DockerCommands.howToUpdate(release)));
    }

    @Test
    void anUnmanagedStartIsNeverSentToThePanel() throws Exception {
        notices(new DeploymentProfile.Unmanaged()).releaseAvailable(release(TestReleases.manifest("3.0.1")));

        verify(notice).publish(anyString(), any(), any(), eq("Replace modl with modl 3.0.1 and start it again."));
    }

    private UpdateNotices notices(DeploymentProfile profile) {
        return new UpdateNotices(notice, new UpdatePlanner(profile, BUILD, () -> 21));
    }

    private SignedRelease release(ReleaseManifestWriter manifest) throws Exception {
        return SignedRelease.verify(signer.envelope(manifest), signer.keys());
    }
}
