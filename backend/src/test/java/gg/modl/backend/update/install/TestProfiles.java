package gg.modl.backend.update.install;

import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.version.ReleaseVersion;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

final class TestProfiles {
    private TestProfiles() {
    }

    static DeploymentProfile jar(String launcherVersion, Set<String> keyIds) {
        return new DeploymentProfile.SupervisedJar(LauncherProtocol.Descriptor.ofThisLauncher(ReleaseVersion.parse(launcherVersion),
            keyIds, Path.of("/data").toAbsolutePath()));
    }

    static DeploymentProfile embedded(String pluginVersion, Set<String> keyIds, Runnable restart) {
        return new DeploymentProfile.Embedded(EmbeddedHostContract.Inputs.builder(Map.of(), (level, message) -> {
            }, budget -> {
            }, ReleaseVersion.parse(pluginVersion), new ArrayList<>(keyIds))
            .updates(version -> CompletableFuture.completedFuture(null), restart)
            .panelRestart(restart)
            .build());
    }

    static DeploymentProfile embeddedWithoutPanelRestart(String pluginVersion) {
        return new DeploymentProfile.Embedded(EmbeddedHostContract.Inputs.builder(Map.of(), (level, message) -> {
        }, budget -> {
        }, ReleaseVersion.parse(pluginVersion), new ArrayList<>()).build());
    }
}
