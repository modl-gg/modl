package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.release.ArtifactFiles;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

final class UpdateFolderSwap implements JarSwap {
    private final RunningJar running;
    private final @Nullable Path folder;

    UpdateFolderSwap(RunningJar running, Optional<Path> folder) {
        this.running = running;
        this.folder = folder.map(path -> path.toAbsolutePath().normalize()).orElse(null);
    }

    @Override
    public boolean appliedByTheServer() {
        return true;
    }

    @Override
    public void requirePossible() throws SelfUpdateException {
        Path updates = requireFolder();
        if (!updates.startsWith(running.directory()) || updates.equals(running.directory())) {
            throw new SelfUpdateException(PluginUpdateProblem.JAR_NOT_FOUND, running.file() + " is not in the plugins folder, so the"
                    + " server does not update it");
        }
        running.requireReplaceable();
    }

    @Override
    public void place(Path source, String sha256) throws SelfUpdateException {
        Path updates = requireFolder();
        try {
            Files.createDirectories(updates);
        } catch (IOException unwritable) {
            throw DiskProblem.of(updates, unwritable);
        }
        Path target = updates.resolve(running.name());
        if (holds(target, sha256)) return;
        Optional<Path> chosenByHand = modlJarIn(updates);
        if (chosenByHand.isPresent()) {
            throw new SelfUpdateException(PluginUpdateProblem.JAR_CHANGED, chosenByHand.get() + " already waits for the next restart");
        }
        JarCopy.intoPlace(source, sha256, running, target);
    }

    @Override
    public void withdraw(String sha256) {
        Path updates = folder;
        if (updates == null) return;
        Path target = updates.resolve(running.name());
        if (holds(target, sha256)) JarCopy.discard(target);
    }

    @Override
    public void removeLeftovers() {
        JarCopy.discard(running.directory().resolve(JarCopy.PARTIAL_NAME));
    }

    private Path requireFolder() throws SelfUpdateException {
        Path updates = folder;
        if (updates == null) {
            throw new SelfUpdateException(PluginUpdateProblem.UPDATE_FOLDER_OFF, "this server has no update folder"
                    + " (settings.update-folder in bukkit.yml is empty)");
        }
        return updates;
    }

    private static boolean holds(Path file, String sha256) {
        try {
            return Files.isRegularFile(file) && ArtifactFiles.sha256(file).equals(sha256);
        } catch (IOException unreadable) {
            return false;
        }
    }

    private static Optional<Path> modlJarIn(Path directory) {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path file : files) {
                if (ModlJar.is(file)) return Optional.of(file);
            }
            return Optional.empty();
        } catch (IOException | DirectoryIteratorException unlisted) {
            return Optional.empty();
        }
    }
}
