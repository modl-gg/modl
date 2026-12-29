package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class OwnedDirectories {
    static final List<String> PARTIAL_SUFFIXES = Collections.unmodifiableList(Arrays.asList(".part", ".partial",
            ReleaseArtifacts.ENVELOPE_PARTIAL_SUFFIX));
    static final long PARTIAL_GRACE_MILLIS = TimeUnit.MINUTES.toMillis(10);

    private final Path serverDirectory;
    private final Path libraryDirectory;
    private final UpdateFiles files;
    private final Supplier<Set<ReleaseVersion>> held;
    private final PluginLogger logger;

    OwnedDirectories(Path serverDirectory, Path libraryDirectory, UpdateFiles files, Supplier<Set<ReleaseVersion>> held,
                     PluginLogger logger) {
        this.serverDirectory = serverDirectory;
        this.libraryDirectory = libraryDirectory;
        this.files = files;
        this.held = held;
        this.logger = logger;
    }

    public static OwnedDirectories forPaths(EmbeddedServerPaths paths, UpdateFiles files, Supplier<Set<ReleaseVersion>> held,
                                     PluginLogger logger) {
        return new OwnedDirectories(paths.getServerDirectory(), paths.getLibraryDirectory(), files, held, logger);
    }

    public Path libraryDirectory() {
        return libraryDirectory;
    }

    void sweepForStart(ReleaseVersion base, Set<ReleaseVersion> versionsInUse) {
        Set<ReleaseVersion> heldVersions = held.get();
        Set<String> keptArchives = archivesOf(base, heldVersions);
        Set<ReleaseVersion> keptVersions = new LinkedHashSet<>(versionsInUse);
        keptVersions.addAll(heldVersions);
        long partialsBefore = System.currentTimeMillis() - PARTIAL_GRACE_MILLIS;
        for (Path entry : entries(serverDirectory)) {
            String name = entry.getFileName().toString();
            boolean otherArchive = ArtifactKind.EMBEDDED.namesSomeVersion(name) && !keptArchives.contains(name);
            if (Files.isRegularFile(entry) && (otherArchive || (isPartial(name) && olderThan(entry, partialsBefore)))) delete(entry);
        }
        List<Path> remaining = files.deleteVersionsExcept(keptVersions);
        if (!remaining.isEmpty()) logger.debug("Could not remove the update files in " + remaining);
        for (ReleaseVersion version : keptVersions) removePartials(files.versionDirectory(version), partialsBefore);
    }

    private static Set<String> archivesOf(ReleaseVersion base, Set<ReleaseVersion> heldVersions) {
        Set<String> names = new HashSet<>();
        names.add(ArtifactKind.EMBEDDED.fileName(base));
        for (ReleaseVersion version : heldVersions) names.add(ArtifactKind.EMBEDDED.fileName(version));
        return names;
    }

    public void removeStaleLibraries(Set<String> expectedFileNames) throws IOException {
        if (!Files.isDirectory(libraryDirectory) || !held.get().isEmpty()) return;
        try (DirectoryStream<Path> libraries = Files.newDirectoryStream(libraryDirectory)) {
            for (Path library : libraries) {
                if (Files.isRegularFile(library) && !expectedFileNames.contains(library.getFileName().toString())) delete(library);
            }
        } catch (DirectoryIteratorException unlisted) {
            throw unlisted.getCause();
        }
    }

    private void removePartials(Path directory, long partialsBefore) {
        for (Path entry : entries(directory)) {
            if (Files.isRegularFile(entry) && isPartial(entry.getFileName().toString()) && olderThan(entry, partialsBefore)) {
                delete(entry);
            }
        }
    }

    private static boolean isPartial(String name) {
        for (String suffix : PARTIAL_SUFFIXES) {
            if (name.endsWith(suffix)) return true;
        }
        return false;
    }

    private static boolean olderThan(Path file, long millis) {
        try {
            return Files.getLastModifiedTime(file).toMillis() < millis;
        } catch (IOException unreadable) {
            return false;
        }
    }

    private List<Path> entries(Path directory) {
        if (!Files.isDirectory(directory)) return Collections.emptyList();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            List<Path> listed = new ArrayList<>();
            for (Path entry : entries) listed.add(entry);
            return Collections.unmodifiableList(listed);
        } catch (IOException | DirectoryIteratorException unlisted) {
            logger.debug("Could not list " + directory + ": " + unlisted.getMessage());
            return Collections.emptyList();
        }
    }

    private void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException inUse) {
            logger.debug("Could not remove " + file + ": " + inUse.getMessage());
        }
    }
}
