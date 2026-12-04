package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.update.DeploymentDetector;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.check.SignedTestRelease;
import gg.modl.backend.update.guard.UpdatePhaseReporter;
import gg.modl.update.EmbeddedUpdateContract;
import gg.modl.update.HostDescriptor;
import gg.modl.update.ReleaseKeys;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.UpdateFiles;
import java.time.Clock;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class DefaultUpdateInstallerAvailabilityTest {
    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));

    @Test
    void dockerIsToldToInstallTheMinimumVersionFirst() throws Exception {
        SignedTestRelease signer = new SignedTestRelease();
        DefaultUpdateInstaller installer = installer(DeploymentDetector.DOCKER, signer.keys());
        try {
            assertThat(installer.availability(signer.release("3.2.0", "3.1.0"))).isEqualTo(Installability.UPGRADE_PATH_UNSUPPORTED);
            assertThat(installer.availability(signer.release("3.0.1", "3.0.0"))).isEqualTo(Installability.DOCKER);
        } finally {
            installer.stop();
        }
    }

    @Test
    void aBuiltInPanelInstallsOnlyReleasesThatItsPluginAccepts() throws Exception {
        SignedTestRelease signer = new SignedTestRelease();
        DefaultUpdateInstaller stable = embeddedInstaller(signer, "3.0.0");
        DefaultUpdateInstaller candidate = embeddedInstaller(signer, "3.0.0-rc.1");
        try {
            assertThat(stable.availability(signer.release("3.0.1", "3.0.0"))).isEqualTo(Installability.AVAILABLE);
            assertThat(stable.availability(signer.release("3.0.1-rc.1", "3.0.0"))).isEqualTo(Installability.PLUGIN_JAR_REQUIRED);
            assertThat(stable.availability(signer.release("3.1.0", "3.0.0"))).isEqualTo(Installability.PLUGIN_JAR_REQUIRED);
            assertThat(candidate.availability(signer.release("3.0.1", "3.0.0"))).isEqualTo(Installability.PLUGIN_JAR_REQUIRED);
        } finally {
            stable.stop();
            candidate.stop();
        }
    }

    private static DefaultUpdateInstaller embeddedInstaller(SignedTestRelease signer, String pluginVersion) {
        HostDescriptor host = new HostDescriptor(EmbeddedUpdateContract.HOST_API, ReleaseVersion.parse(pluginVersion),
            signer.keys().keyIds());
        EmbeddedUpdateInputs inputs = new EmbeddedUpdateInputs(version -> CompletableFuture.completedFuture(null), () -> { },
            phase -> { }, host);
        UpdateHosts hosts = new UpdateHosts(new EmbeddedHostBridge(inputs, mock(UpdateFiles.class), BUILD), UpdatePhaseReporter.NONE);
        return installer(hosts, DeploymentDetector.EMBEDDED, signer.keys());
    }

    private static DefaultUpdateInstaller installer(String deployment, ReleaseKeys keys) {
        return installer(mock(UpdateHosts.class), deployment, keys);
    }

    private static DefaultUpdateInstaller installer(UpdateHosts hosts, String deployment, ReleaseKeys keys) {
        return new DefaultUpdateInstaller(hosts, new DeploymentDetector(deployment), BUILD, keys, mock(UpdateFiles.class),
            mock(UpdateProperties.class), mock(InstallPreflight.class), mock(ArtifactDownloader.class), mock(PanelActionAuditor.class),
            mock(InstanceContext.class), new DataDirectoryProperties(null), Clock.systemUTC());
    }
}
