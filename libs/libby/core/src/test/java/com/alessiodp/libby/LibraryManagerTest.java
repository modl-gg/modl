package com.alessiodp.libby;

import com.alessiodp.libby.classloader.ClassLoaderHelper;
import com.alessiodp.libby.logging.LogLevel;
import com.alessiodp.libby.logging.adapters.LogAdapter;
import com.alessiodp.libby.relocation.Relocation;
import com.alessiodp.libby.relocation.RelocationHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LibraryManagerTest {
    private static final String ARTIFACT_PATH = "org/example/lib/1.0/lib-1.0.jar";
    private static final byte[] CONTENT = "library classes".getBytes(StandardCharsets.UTF_8);
    private static final byte[] RELOCATED = "relocated classes".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path temp;

    private Path repository;
    private Path libraries;
    private TestLibraryManager manager;

    @BeforeEach
    void createRepository() throws IOException {
        repository = temp.resolve("repository");
        Files.createDirectories(repository.resolve(ARTIFACT_PATH).getParent());
        Files.write(repository.resolve(ARTIFACT_PATH), CONTENT);
        manager = new TestLibraryManager(temp.resolve("plugin"));
        manager.addRepository(repository.toUri().toString());
        libraries = temp.resolve("plugin/lib");
    }

    @Test
    void reusesAnIntactLibraryWithoutDownloadingItAgain() throws Exception {
        Path first = manager.downloadLibrary(library(CONTENT));
        Files.delete(repository.resolve(ARTIFACT_PATH));

        Path second = manager.downloadLibrary(library(CONTENT));

        assertEquals(first, second);
        assertArrayEquals(CONTENT, Files.readAllBytes(second));
    }

    @Test
    void downloadsALibraryAgainWhenTheCachedCopyNoLongerMatchesItsChecksum() throws Exception {
        Path file = manager.downloadLibrary(library(CONTENT));
        Files.write(file, "tampered".getBytes(StandardCharsets.UTF_8));

        manager.downloadLibrary(library(CONTENT));

        assertArrayEquals(CONTENT, Files.readAllBytes(file));
    }

    @Test
    void failsWithTheReasonWhenNoRepositoryServesAMatchingFile() {
        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> manager.downloadLibrary(library("expected".getBytes(StandardCharsets.UTF_8))));

        assertTrue(failure.getMessage().contains("SHA-256"), failure.getMessage());
        assertFalse(Files.exists(libraries.resolve(ARTIFACT_PATH)));
    }

    @Test
    void loadsALibraryWithADirectUrlFromThatUrl() throws Exception {
        Path bundled = temp.resolve("bundled/lib-1.0.jar");
        Files.createDirectories(bundled.getParent());
        Files.write(bundled, CONTENT);
        Files.delete(repository.resolve(ARTIFACT_PATH));

        Path file = manager.downloadLibrary(builder(CONTENT).url(bundled.toUri().toString()).build());

        assertArrayEquals(CONTENT, Files.readAllBytes(file));
    }

    @Test
    void neverFallsBackToARepositoryWhenTheDirectUrlDoesNotMatch() throws Exception {
        Path bundled = temp.resolve("bundled/lib-1.0.jar");
        Files.createDirectories(bundled.getParent());
        Files.write(bundled, "damaged".getBytes(StandardCharsets.UTF_8));
        String direct = bundled.toUri().toString();
        Library library = builder(CONTENT).url(direct).build();

        RuntimeException failure = assertThrows(RuntimeException.class, () -> manager.downloadLibrary(library));

        assertEquals(Collections.singletonList(direct), new ArrayList<>(manager.resolveLibrary(library)));
        assertTrue(failure.getMessage().contains(direct), failure.getMessage());
        assertTrue(failure.getMessage().contains("SHA-256"), failure.getMessage());
        assertEquals(Collections.<Path>emptyList(), regularFilesIn(libraries));
    }

    @Test
    void keepsOnlyTheRetainedLibrariesAndTheRelocationToolsAcrossUpgrades() throws Exception {
        Library library = relocatedLibrary(CONTENT);
        Path current = manager.downloadLibrary(library(CONTENT));
        Path relocated = libraries.resolve(library.getRelocatedPath());
        Path relocatedDigest = digestOf(relocated);
        Path relocationTool = libraries.resolve(RelocationHelper.LIBRARIES.get(0).getPath());
        Path olderVersion = libraries.resolve("org/example/lib/0.9/lib-0.9.jar");
        Path staleRelocation = current.resolveSibling("lib-1.0.jar-relocated-12345.jar");
        Path staleRelocationDigest = digestOf(staleRelocation);
        Path abandonedDownload = current.resolveSibling("lib-1.0.jar.4711.part");
        Path droppedLibrary = libraries.resolve("com/google/guava/guava/33.4.0-jre/guava-33.4.0-jre.jar");
        for (Path file : new Path[]{relocated, relocatedDigest, relocationTool, olderVersion, staleRelocation,
                staleRelocationDigest, abandonedDownload, droppedLibrary}) {
            Files.createDirectories(file.getParent());
            Files.write(file, CONTENT);
        }

        manager.retainOnly(Collections.singletonList(library));

        assertTrue(Files.exists(current));
        assertTrue(Files.exists(relocated));
        assertTrue(Files.exists(relocatedDigest));
        assertTrue(Files.exists(relocationTool));
        assertFalse(Files.exists(olderVersion.getParent()));
        assertFalse(Files.exists(staleRelocation));
        assertFalse(Files.exists(staleRelocationDigest));
        assertFalse(Files.exists(abandonedDownload));
        assertFalse(Files.exists(libraries.resolve("com")));
        assertTrue(Files.isDirectory(libraries));
    }

    @Test
    void aLinkedLibraryFolderKeepsTheLinkAndTheRetainedLibraries() throws Exception {
        Path shared = Files.createDirectories(temp.resolve("shared"));
        Files.createDirectories(libraries.getParent());
        assumeTrue(linked(libraries, shared));
        Path current = manager.downloadLibrary(library(CONTENT));
        Path olderVersion = libraries.resolve("org/example/lib/0.9/lib-0.9.jar");
        Files.createDirectories(olderVersion.getParent());
        Files.write(olderVersion, CONTENT);

        manager.retainOnly(Collections.singletonList(library(CONTENT)));

        assertTrue(Files.isSymbolicLink(libraries));
        assertArrayEquals(CONTENT, Files.readAllBytes(current));
        assertFalse(Files.exists(olderVersion.getParent()));
    }

    @Test
    void retainingIntoAMissingDirectoryDoesNothing() {
        manager.retainOnly(Collections.<Library>emptyList());

        assertFalse(Files.exists(libraries));
    }

    @Test
    void reusesARelocatedCopyThatMatchesItsRecordedDigest() throws Exception {
        Library library = relocatedLibrary(CONTENT);
        Path first = manager.downloadLibrary(library);

        Path second = manager.downloadLibrary(library);

        assertEquals(first, second);
        assertEquals(libraries.resolve(library.getRelocatedPath()), second);
        assertEquals(1, manager.relocations);
        assertArrayEquals(RELOCATED, Files.readAllBytes(second));
        assertTrue(Files.isRegularFile(digestOf(second)));
    }

    @Test
    void relocatesAgainWhenTheRelocatedCopyNoLongerMatchesItsDigest() throws Exception {
        Library library = relocatedLibrary(CONTENT);
        Path relocated = manager.downloadLibrary(library);
        Files.write(relocated, new byte[0]);

        Path loaded = manager.downloadLibrary(library);

        assertEquals(relocated, loaded);
        assertEquals(2, manager.relocations);
        assertArrayEquals(RELOCATED, Files.readAllBytes(loaded));
    }

    @Test
    void relocatesAgainWhenTheRelocatedCopyHasNoDigest() throws Exception {
        Library library = relocatedLibrary(CONTENT);
        Path relocated = libraries.resolve(library.getRelocatedPath());
        Files.createDirectories(relocated.getParent());
        Files.write(relocated, "torn".getBytes(StandardCharsets.UTF_8));

        Path loaded = manager.downloadLibrary(library);

        assertEquals(relocated, loaded);
        assertEquals(1, manager.relocations);
        assertArrayEquals(RELOCATED, Files.readAllBytes(loaded));
        assertTrue(Files.isRegularFile(digestOf(loaded)));
        assertEquals(Arrays.asList(libraries.resolve(ARTIFACT_PATH), loaded, digestOf(loaded)), regularFilesIn(libraries));
    }

    @Test
    void refusesADownloadLargerThanTheDeclaredSizeAndLeavesNothingBehind() throws Exception {
        Library library = builder(CONTENT).size(CONTENT.length - 1).build();

        RuntimeException failure = assertThrows(RuntimeException.class, () -> manager.downloadLibrary(library));

        assertTrue(failure.getMessage().contains("expected " + (CONTENT.length - 1) + " bytes"), failure.getMessage());
        assertEquals(Collections.<Path>emptyList(), regularFilesIn(libraries));
    }

    @Test
    void keepsTheJavaAgentLibraryOfTheClassLoaderFallback() throws Exception {
        Path agent = libraries.resolve(ClassLoaderHelper.AGENT_LIBRARIES.get(0).getPath());
        Files.createDirectories(agent.getParent());
        Files.write(agent, CONTENT);

        manager.retainOnly(Collections.<Library>emptyList());

        assertTrue(Files.exists(agent));
    }

    @Test
    void relocatedCopiesAreKeyedByTheLibraryChecksum() throws Exception {
        Library current = relocatedLibrary(CONTENT);
        Library changed = relocatedLibrary("changed".getBytes(StandardCharsets.UTF_8));

        assertNotEquals(current.getRelocatedPath(), changed.getRelocatedPath());
        assertEquals(current.getRelocatedPath(), relocatedLibrary(CONTENT).getRelocatedPath());
    }

    private static boolean linked(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (IOException | UnsupportedOperationException e) {
            return false;
        }
    }

    private static Path digestOf(Path relocated) {
        return relocated.resolveSibling(relocated.getFileName() + ".sha256");
    }

    private static List<Path> regularFilesIn(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return Collections.emptyList();
        }
        try (Stream<Path> files = Files.walk(directory)) {
            return files.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        }
    }

    private static Library library(byte[] content) throws NoSuchAlgorithmException {
        return builder(content).build();
    }

    private static Library relocatedLibrary(byte[] content) throws NoSuchAlgorithmException {
        return builder(content).relocate("org{}example", "shaded{}example").build();
    }

    private static Library.Builder builder(byte[] content) throws NoSuchAlgorithmException {
        return Library.builder()
                .groupId("org{}example")
                .artifactId("lib")
                .version("1.0")
                .checksum(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private static final class TestLibraryManager extends LibraryManager {
        private int relocations;

        private TestLibraryManager(Path dataDirectory) {
            super(new SilentAdapter(), dataDirectory, "lib");
        }

        @Override
        protected void addToClasspath(Path file) {
        }

        @Override
        protected void applyRelocations(Path in, Path out, Collection<Relocation> rules) {
            relocations++;
            try {
                Files.write(out, RELOCATED);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private static final class SilentAdapter implements LogAdapter {
        @Override
        public void log(LogLevel level, String message) {
        }

        @Override
        public void log(LogLevel level, String message, Throwable throwable) {
        }
    }
}
