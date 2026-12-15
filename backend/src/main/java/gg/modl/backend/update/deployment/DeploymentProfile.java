package gg.modl.backend.update.deployment;

import gg.modl.backend.update.check.DockerCommands;
import gg.modl.backend.update.deployment.LauncherProtocol.Capability;
import gg.modl.backend.update.deployment.LauncherProtocol.Descriptor;
import gg.modl.backend.update.install.InstanceRestart.Mode;
import gg.modl.update.ArtifactKind;
import gg.modl.update.EmbeddedHostContract;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.TransactionKind;
import gg.modl.update.UpdateEligibility.Host;
import java.util.Optional;
import java.util.function.LongConsumer;

public sealed interface DeploymentProfile {
    String label();

    Host eligibilityHost();

    Optional<ReleaseVersion> hostVersion();

    Optional<TransactionKind> updateKind();

    Mode restartMode();

    boolean supervisesStarts();

    default boolean sharesPluginConsole() {
        return false;
    }

    default LongConsumer hostProgress() {
        return budgetSeconds -> {
        };
    }

    String startInstruction(ReleaseVersion version);

    String replaceInstruction(ReleaseVersion version);

    default Optional<ArtifactKind> artifactKind() {
        return updateKind().map(kind -> kind == TransactionKind.EMBEDDED ? ArtifactKind.EMBEDDED : ArtifactKind.SERVER);
    }

    record Embedded(EmbeddedHostContract.Inputs inputs) implements DeploymentProfile {
        @Override
        public String label() {
            return "embedded";
        }

        @Override
        public Host eligibilityHost() {
            return inputs.managesUpdates() ? Host.embeddedPlugin(inputs.hostVersion(), inputs.hostKeyIds()) : Host.unmanaged();
        }

        @Override
        public Optional<ReleaseVersion> hostVersion() {
            return Optional.of(inputs.hostVersion());
        }

        @Override
        public Optional<TransactionKind> updateKind() {
            return inputs.managesUpdates() ? Optional.of(TransactionKind.EMBEDDED) : Optional.empty();
        }

        @Override
        public Mode restartMode() {
            return inputs.panelRestart() != null ? Mode.IN_PLACE : Mode.MANUAL;
        }

        @Override
        public boolean supervisesStarts() {
            return true;
        }

        @Override
        public boolean sharesPluginConsole() {
            return true;
        }

        @Override
        public LongConsumer hostProgress() {
            return inputs.progress();
        }

        @Override
        public String startInstruction(ReleaseVersion version) {
            return "Install the modl " + version + " plugin jar and restart the server";
        }

        @Override
        public String replaceInstruction(ReleaseVersion version) {
            return "Replace the modl plugin jar with modl " + version + " and restart the server.";
        }
    }

    record SupervisedJar(Descriptor launcher) implements DeploymentProfile {
        @Override
        public String label() {
            return "jar";
        }

        @Override
        public Host eligibilityHost() {
            return launcher.can(Capability.UPDATE) ? Host.jarLauncher(launcher.version(), launcher.keyIds()) : Host.unmanaged();
        }

        @Override
        public Optional<ReleaseVersion> hostVersion() {
            return Optional.of(launcher.version());
        }

        @Override
        public Optional<TransactionKind> updateKind() {
            return launcher.can(Capability.UPDATE) ? Optional.of(TransactionKind.JAR) : Optional.empty();
        }

        @Override
        public Mode restartMode() {
            return launcher.can(Capability.RESTART) ? Mode.IN_PLACE : Mode.MANUAL;
        }

        @Override
        public boolean supervisesStarts() {
            return true;
        }

        @Override
        public String startInstruction(ReleaseVersion version) {
            return "Start the modl " + version + " server jar again";
        }

        @Override
        public String replaceInstruction(ReleaseVersion version) {
            return "Stop modl, replace its jar with modl " + version + ", and start it again.";
        }
    }

    record Docker() implements DeploymentProfile {
        @Override
        public String label() {
            return "docker";
        }

        @Override
        public Host eligibilityHost() {
            return Host.docker();
        }

        @Override
        public Optional<ReleaseVersion> hostVersion() {
            return Optional.empty();
        }

        @Override
        public Optional<TransactionKind> updateKind() {
            return Optional.empty();
        }

        @Override
        public Mode restartMode() {
            return Mode.EXIT;
        }

        @Override
        public boolean supervisesStarts() {
            return false;
        }

        @Override
        public String startInstruction(ReleaseVersion version) {
            return "Set MODL_IMAGE_TAG=" + version + " in .env and run " + DockerCommands.PULL_AND_RESTART;
        }

        @Override
        public String replaceInstruction(ReleaseVersion version) {
            return startInstruction(version) + ".";
        }
    }

    record Unmanaged() implements DeploymentProfile {
        @Override
        public String label() {
            return "unmanaged";
        }

        @Override
        public Host eligibilityHost() {
            return Host.unmanaged();
        }

        @Override
        public Optional<ReleaseVersion> hostVersion() {
            return Optional.empty();
        }

        @Override
        public Optional<TransactionKind> updateKind() {
            return Optional.empty();
        }

        @Override
        public Mode restartMode() {
            return Mode.MANUAL;
        }

        @Override
        public boolean supervisesStarts() {
            return false;
        }

        @Override
        public String startInstruction(ReleaseVersion version) {
            return "Start modl " + version + " again";
        }

        @Override
        public String replaceInstruction(ReleaseVersion version) {
            return "Replace modl with modl " + version + " and start it again.";
        }
    }
}
