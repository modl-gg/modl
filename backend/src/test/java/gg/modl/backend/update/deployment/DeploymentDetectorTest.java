package gg.modl.backend.update.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.startup.StartRefusedException;
import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.release.UpdateEligibility.HostKind;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class DeploymentDetectorTest {
    private static final String KEY = "0123456789abcdef";

    @Test
    void aLaunchedJarIsSupervised() {
        DeploymentProfile profile = DeploymentDetector.resolve("", "version=3.0.0;capabilities=restart,update;keys=" + KEY, null);

        assertThat(profile).isInstanceOf(DeploymentProfile.SupervisedJar.class);
        assertThat(profile.eligibilityHost().kind()).isEqualTo(HostKind.JAR_LAUNCHER);
        assertThat(profile.updateKind()).contains(TransactionKind.JAR);
        assertThat(profile.supervisesStarts()).isTrue();
        assertThat(profile.hostVersion()).contains(ReleaseVersion.parse("3.0.0"));
    }

    @Test
    void aLauncherWithoutCapabilitiesOffersNoInstallsOrRestarts() {
        DeploymentProfile profile = DeploymentDetector.resolve(null, "version=3.0.0", null);

        assertThat(profile.eligibilityHost().kind()).isEqualTo(HostKind.UNMANAGED);
        assertThat(profile.updateKind()).isEmpty();
    }

    @Test
    void anInvalidLauncherDescriptorFailsTheStartClearly() {
        assertThatThrownBy(() -> DeploymentDetector.resolve("", "capabilities=restart", null))
            .isInstanceOf(StartRefusedException.class)
            .hasMessageContaining("MODL_LAUNCHER");
    }

    @Test
    void dockerAndUnmanagedRunUnsupervised() {
        DeploymentProfile docker = DeploymentDetector.resolve("Docker", null, null);
        DeploymentProfile unmanaged = DeploymentDetector.resolve(null, null, null);

        assertThat(docker).isInstanceOf(DeploymentProfile.Docker.class);
        assertThat(docker.supervisesStarts()).isFalse();
        assertThat(unmanaged).isInstanceOf(DeploymentProfile.Unmanaged.class);
        assertThat(unmanaged.supervisesStarts()).isFalse();
    }

    @Test
    void onlyASupervisedStartOfAnInstalledUpdateReturnsByItself() {
        DeploymentProfile supervised = DeploymentDetector.resolve("", "version=3.0.0;capabilities=restart,update;keys=" + KEY, null);
        DeploymentProfile unmanaged = DeploymentDetector.resolve(null, null, null);

        assertThat(supervised.returnsByItself(update(TransactionKind.JAR))).isTrue();
        assertThat(supervised.returnsByItself(update(TransactionKind.MANUAL))).isFalse();
        assertThat(unmanaged.returnsByItself(update(TransactionKind.JAR))).isFalse();
    }

    @Test
    void anUnknownDeploymentIsRefused() {
        assertThatThrownBy(() -> DeploymentDetector.resolve("kubernetes", null, null)).isInstanceOf(StartRefusedException.class);
    }

    @Test
    void anEmbeddedStartNeedsItsHostInputs() {
        assertThatThrownBy(() -> DeploymentDetector.resolve("embedded", null, null)).isInstanceOf(StartRefusedException.class);
    }

    @Test
    void anEmbeddedHostThatManagesUpdatesIsAnEligiblePluginHost() {
        DeploymentProfile profile = DeploymentDetector.resolve("embedded", "version=9.9.9", inputs(true));

        assertThat(profile).isInstanceOf(DeploymentProfile.Embedded.class);
        assertThat(profile.eligibilityHost().kind()).isEqualTo(HostKind.EMBEDDED_PLUGIN);
        assertThat(profile.updateKind()).contains(TransactionKind.EMBEDDED);
        assertThat(profile.sharesPluginConsole()).isTrue();
    }

    @Test
    void anEmbeddedHostWithoutUpdateCallbacksCannotInstall() {
        DeploymentProfile profile = DeploymentDetector.resolve("embedded", null, inputs(false));

        assertThat(profile.eligibilityHost().kind()).isEqualTo(HostKind.UNMANAGED);
        assertThat(profile.updateKind()).isEmpty();
    }

    private static UpdateTransaction update(TransactionKind kind) {
        return UpdateTransaction.builder("t", kind, ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.1"), Instant.EPOCH).build();
    }

    static EmbeddedHostContract.Inputs inputs(boolean managesUpdates) {
        EmbeddedHostContract.Inputs.Builder builder = EmbeddedHostContract.Inputs.builder(Map.of(), (level, message) -> {
        }, budget -> {
        }, ReleaseVersion.parse("3.0.0"), List.of(KEY));
        if (managesUpdates) {
            builder.updates(version -> CompletableFuture.completedFuture(null), () -> {
            }).panelRestart(() -> {
            });
        }
        return builder.build();
    }
}
