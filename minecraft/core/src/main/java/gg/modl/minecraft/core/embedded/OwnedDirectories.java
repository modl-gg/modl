package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.ArtifactKind;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.UpdateFiles;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class OwnedDirectories {
    static final List<String> PARTIAL_SUFFIXES = Collections.unmodifiableList(Arrays.asList(".part", ".partial",
            ReleaseArtifacts.ENVELOPE_PARTIAL_SUFFIX));
    static final long PARTIAL_GRACE_MILLIS = TimeUnit.MINUTES.toMillis(10);
    private static final String ARCHIVE_PREFIX = "modl-embedded-";

    private final Path serverDirectory;
    private final Path libraryDirectory;
    private final UpdateFiles files;
    private final PluginLogger logger;

    OwnedDirectories(Path serverDirectory, Path libraryDirectory, UpdateFiles files, PluginLogger logger) {
        this.serverDirectory = serverDirectory;
        this.libraryDirectory = libraryDirectory;
        this.files = files;
        this.logger = logger;
    }

    static OwnedDirectories forPaths(EmbeddedServerPaths paths, UpdateFiles files, PluginLogger logger) {
        return new OwnedDirectories(paths.getServerDirectory(), paths.getLibraryDirectory(), files, logger);
    }

    Path libraryDirectory() {
        return libraryDirectory;
    }

    void sweepForStart(ReleaseVersion base, Set<ReleaseVersion> versionsInUse) {
        String pinnedArchive = ArtifactKind.EMBEDDED.fileName(base);
        long partialsBefore = System.currentTimeMillis() - PARTIAL_GRACE_MILLIS;
        for (Path entry : entries(serverDirectory)) {
            String name = entry.getFileName().toString();
            boolean otherArchive = name.startsWith(ARCHIVE_PREFIX) && !name.equals(pinnedArchive);
            if (Files.isRegularFile(entry) && (otherArchive || (isPartial(name) && olderThan(entry, partialsBefore)))) delete(entry);
        }
        List<Path> remaining = files.deleteVersionsExcept(versionsInUse);
        if (!remaining.isEmpty()) logger.debug("Could not remove the update files in " + remaining);
        for (ReleaseVersion version : versionsInUse) removePartials(files.versionDirectory(version), partialsBefore);
    }

    void removeStaleLibraries(Set<String> expectedFileNames) throws IOException {
        if (!Files.isDirectory(libraryDirectory)) return;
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
