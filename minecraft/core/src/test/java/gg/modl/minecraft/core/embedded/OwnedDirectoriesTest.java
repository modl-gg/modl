package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static gg.modl.minecraft.core.embedded.EmbeddedReleases.NEXT_PATCH;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PATCH;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PLUGIN;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnedDirectoriesTest {
    private static final long STALE_AFTER_MILLIS = TimeUnit.MINUTES.toMillis(10);
    private static final long MARGIN_MILLIS = TimeUnit.MINUTES.toMillis(1);

    @TempDir
    Path temp;

    private EmbeddedServerPaths paths;
    private UpdateFiles files;
    private OwnedDirectories directories;
    private Set<ReleaseVersion> held = Set.of();

    @BeforeEach
    void useAPluginFolder() {
        paths = EmbeddedServerPaths.forPluginDataFolder(temp.resolve("modl"));
        files = new UpdateFiles(paths.getDataDirectory());
        directories = OwnedDirectories.forPaths(paths, files, () -> held, new RecordingPluginLogger());
    }

    @Test
    void theArchiveOfAnotherVersionGoesAndThePinnedOneStays() throws Exception {
        Path pinned = file(paths.getServerDirectory(), EmbeddedReleases.archiveName(PLUGIN));
        Path other = file(paths.getServerDirectory(), EmbeddedReleases.archiveName(PATCH));

        directories.sweepForStart(PLUGIN, Set.of());

        assertTrue(Files.exists(pinned));
        assertFalse(Files.exists(other));
    }

    @Test
    void whatAnOpenUpdateOfThePluginStillNeedsStays() throws Exception {
        Path next = file(paths.getServerDirectory(), EmbeddedReleases.archiveName(NEXT_PATCH));
        Path unused = file(paths.getServerDirectory(), EmbeddedReleases.archiveName(PATCH));
        Path nextFiles = Files.createDirectories(files.versionDirectory(NEXT_PATCH));
        Path library = file(paths.getLibraryDirectory(), "next.jar");
        held = Set.of(PLUGIN, NEXT_PATCH);

        directories.sweepForStart(PLUGIN, Set.of());
        directories.removeStaleLibraries(Set.of());

        assertTrue(Files.exists(next));
        assertFalse(Files.exists(unused));
        assertTrue(Files.isDirectory(nextFiles));
        assertTrue(Files.exists(library));

        held = Set.of();
        directories.sweepForStart(PLUGIN, Set.of());
        directories.removeStaleLibraries(Set.of());

        assertFalse(Files.exists(next));
        assertFalse(Files.exists(nextFiles));
        assertFalse(Files.exists(library));
    }

    @Test
    void aPartialFileGoesOnceNoDownloadCanStillBeWritingIt() throws Exception {
        for (String suffix : OwnedDirectories.PARTIAL_SUFFIXES) {
            Path stale = aged(file(paths.getServerDirectory(), "stale" + suffix), STALE_AFTER_MILLIS + MARGIN_MILLIS);
            Path fresh = aged(file(paths.getServerDirectory(), "fresh" + suffix), STALE_AFTER_MILLIS - MARGIN_MILLIS);

            directories.sweepForStart(PLUGIN, Set.of());

            assertFalse(Files.exists(stale), suffix);
            assertTrue(Files.exists(fresh), suffix);
        }
    }

    @Test
    void whatTheOwnerPutBesideTheServerStays() throws Exception {
        Path notes = aged(file(paths.getServerDirectory(), "notes.txt"), STALE_AFTER_MILLIS + MARGIN_MILLIS);
        Path folder = Files.createDirectories(paths.getServerDirectory().resolve(EmbeddedReleases.archiveName(NEXT_PATCH)));

        directories.sweepForStart(PLUGIN, Set.of());

        assertTrue(Files.exists(notes));
        assertTrue(Files.isDirectory(folder));
    }

    @Test
    void onlyTheVersionsInUseStayWithTheirFreshPartials() throws Exception {
        Path used = file(files.versionDirectory(PATCH), EmbeddedReleases.archiveName(PATCH));
        Path fresh = file(files.versionDirectory(PATCH), "fresh.part");
        Path stale = aged(file(files.versionDirectory(PATCH), "stale.part"), STALE_AFTER_MILLIS + MARGIN_MILLIS);
        file(files.versionDirectory(NEXT_PATCH), EmbeddedReleases.archiveName(NEXT_PATCH));

        directories.sweepForStart(PLUGIN, Set.of(PATCH));

        assertTrue(Files.exists(used));
        assertTrue(Files.exists(fresh));
        assertFalse(Files.exists(stale));
        assertFalse(Files.exists(files.versionDirectory(NEXT_PATCH)));
    }

    @Test
    void onlyTheExpectedLibrariesStay() throws Exception {
        Path expected = file(paths.getLibraryDirectory(), "spring-core-7.1.0.jar");
        Path earlier = file(paths.getLibraryDirectory(), "spring-core-7.0.0.jar");

        directories.removeStaleLibraries(Set.of("spring-core-7.1.0.jar"));

        assertTrue(Files.exists(expected));
        assertFalse(Files.exists(earlier));
    }

    @Test
    void aFolderThatDoesNotExistYetIsNothingToSweep() throws Exception {
        directories.sweepForStart(PLUGIN, Set.of(PATCH));
        directories.removeStaleLibraries(Set.of());

        assertFalse(Files.exists(paths.getServerDirectory()));
    }

    private static Path file(Path directory, String name) throws IOException {
        Files.createDirectories(directory);
        return Files.write(directory.resolve(name), new byte[] {1});
    }

    private static Path aged(Path file, long millis) throws IOException {
        return Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() - millis));
    }
}
