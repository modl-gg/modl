package gg.modl.backend.update.check;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.update.Deployment;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import org.junit.jupiter.api.Test;

class UpdateNoticesTest {
    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final UpdateNotices notices = new UpdateNotices(notice);

    @Test
    void anUnsupportedUpgradePathNamesTheVersionToInstallFirstEvenOnDocker() throws Exception {
        SignedRelease release = new SignedTestRelease().release("3.2.0", "3.1.0");

        notices.releaseAvailable(release, ReleaseVersion.parse("3.0.0"), Deployment.DOCKER);

        verify(notice).publish(anyString(), any(), any(), eq("Install modl 3.1.0 first, start it once, then this version."));
    }

    @Test
    void aSupportedDockerUpgradePinsTheImage() throws Exception {
        SignedRelease release = new SignedTestRelease().release("3.0.1", "3.0.0");

        notices.releaseAvailable(release, ReleaseVersion.parse("3.0.0"), Deployment.DOCKER);

        verify(notice).publish(anyString(), any(), any(), eq(DockerCommands.howToUpdate(release)));
    }
}
