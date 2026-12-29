package gg.modl.minecraft.core.selfupdate;

import com.alessiodp.libby.download.AtomicFiles;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.release.ArtifactFiles;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

final class KeptJars {
    private static final String PARTIAL_SUFFIX = ".part";

    private final UpdateFiles files;
    private final ArtifactKind kind;

    KeptJars(UpdateFiles files, ArtifactKind kind) {
        this.files = files;
        this.kind = kind;
    }

    void keep(RunningJar running, ReleaseVersion version) throws SelfUpdateException {
        Path kept = files.artifactPath(version, kind);
        Path partial = kept.resolveSibling(kept.getFileName() + PARTIAL_SUFFIX);
        try {
            String original = ArtifactFiles.sha256(running.file());
            if (Files.isRegularFile(kept) && ArtifactFiles.sha256(kept).equals(original)) return;
            Files.createDirectories(kept.getParent());
            Files.copy(running.file(), partial, StandardCopyOption.REPLACE_EXISTING);
            AtomicFiles.forceToDisk(partial);
            if (!ArtifactFiles.sha256(partial).equals(original)) {
                throw new SelfUpdateException(PluginUpdateProblem.JAR_CHANGED, running.file() + " changed while modl copied it");
            }
            AtomicFiles.moveIntoPlace(partial, kept);
        } catch (IOException unwritable) {
            throw DiskProblem.of(kept, unwritable);
        } finally {
            JarCopy.discard(partial);
        }
        running.requireUnchanged();
    }

    Optional<JarFileToPlace> find(ReleaseVersion version) {
        Path kept = files.artifactPath(version, kind);
        if (!ModlJar.is(kept)) return Optional.empty();
        try {
            return Optional.of(new JarFileToPlace(kept, ArtifactFiles.sha256(kept)));
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }
}
