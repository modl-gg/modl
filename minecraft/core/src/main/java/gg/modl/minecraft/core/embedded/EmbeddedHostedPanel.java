package gg.modl.minecraft.core.embedded;

import com.alessiodp.libby.download.LocalFileException;
import gg.modl.minecraft.core.selfupdate.HostedPanel;
import gg.modl.minecraft.core.selfupdate.SelfUpdateException;
import gg.modl.minecraft.core.util.JavaRuntime;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.util.function.BooleanSupplier;

final class EmbeddedHostedPanel implements HostedPanel {
    private final ReleaseArtifacts artifacts;
    private final StartJournal journal;
    private final EmbeddedUpdateSupervisor updates;

    EmbeddedHostedPanel(ReleaseArtifacts artifacts, StartJournal journal, EmbeddedUpdateSupervisor updates) {
        this.artifacts = artifacts;
        this.journal = journal;
        this.updates = updates;
    }

    @Override
    public void requireUpdatable(SignedRelease release) throws SelfUpdateException {
        int java = JavaRuntime.currentFeatureVersion();
        int minJava = release.manifest().minJava();
        if (java < minJava) {
            throw SelfUpdateException.unmet(new UnmetRequirement(PluginRequirements.JAVA, String.valueOf(minJava), String.valueOf(java)));
        }
        if (!release.manifest().artifact(ArtifactKind.EMBEDDED).isPresent()) {
            throw new SelfUpdateException(PluginUpdateProblem.SERVER_UNSUPPORTED, "the release has no built-in panel");
        }
        ReleaseVersion oldest = release.manifest().minUpgradeFrom();
        if (oldest != null && oldest.isNewerThan(running())) {
            throw new SelfUpdateException(PluginUpdateProblem.UPGRADE_PATH, "it needs modl " + oldest + " first");
        }
    }

    @Override
    public void prepare(ReleaseVersion version, BooleanSupplier stopping) throws SelfUpdateException {
        try {
            updates.fetch(version, stopping);
        } catch (EmbeddedServerException | IOException failure) {
            throw new SelfUpdateException(problemOf(failure), "the built-in panel of this version is not ready ("
                    + Throwables.describe(failure) + ")", failure);
        }
    }

    private ReleaseVersion running() throws SelfUpdateException {
        try {
            return journal.running(artifacts.pin().version());
        } catch (EmbeddedServerException | IOException unreadable) {
            throw new SelfUpdateException(PluginUpdateProblem.NOT_WRITABLE, "the panel's update state is not readable ("
                    + Throwables.describe(unreadable) + ")", unreadable);
        }
    }

    private static PluginUpdateProblem problemOf(Exception failure) {
        if (failure.getCause() instanceof LocalFileException) return PluginUpdateProblem.NOT_WRITABLE;
        boolean rejected = failure instanceof EmbeddedServerException
                && ((EmbeddedServerException) failure).failureClass() == FailureClass.INTEGRITY;
        return rejected ? PluginUpdateProblem.RELEASE_REJECTED : PluginUpdateProblem.DOWNLOAD_FAILED;
    }
}
