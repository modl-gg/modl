package gg.modl.minecraft.core.selfupdate;

import com.alessiodp.libby.download.AtomicFiles;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.release.ArtifactFiles;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;

final class JarCopy {
    static final String PARTIAL_NAME = ".modl-update.part";

    private JarCopy() {
    }

    static void intoPlace(Path source, String sha256, RunningJar running, Path target) throws SelfUpdateException {
        Path partial = running.directory().resolve(PARTIAL_NAME);
        try {
            Files.copy(source, partial, StandardCopyOption.REPLACE_EXISTING);
            likeTheRunningJar(running.file(), partial);
            AtomicFiles.forceToDisk(partial);
            if (!ArtifactFiles.sha256(partial).equals(sha256)) {
                throw new SelfUpdateException(PluginUpdateProblem.RELEASE_REJECTED, "the prepared file " + source + " is damaged");
            }
            running.requireUnchanged();
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException unwritable) {
            throw DiskProblem.of(target, unwritable);
        } finally {
            discard(partial);
        }
    }

    static void discard(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException inUse) {
            file.toFile().deleteOnExit();
        }
    }

    private static void likeTheRunningJar(Path running, Path partial) throws IOException {
        try {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(running);
            Files.setPosixFilePermissions(partial, permissions);
        } catch (UnsupportedOperationException | FileSystemException withoutPermissions) {
            if (!Files.isReadable(partial)) throw new IOException(partial + " is not readable", withoutPermissions);
        }
    }
}
