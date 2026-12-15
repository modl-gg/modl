package gg.modl.update;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SurfaceFixturesTest {
    private static final String REGENERATE = "modl.regenerateSurfaceFixtures";
    private static final String SOURCES = "modl.surfaceFixtureSources";

    @TempDir
    Path dataDirectory;

    @Test
    void theReleaseFileMatchesItsFrozenFixture() throws IOException {
        assertMatchesFixture(SurfaceFixtures.RELEASE_FILE, SurfaceFixtures.releaseFile());
    }

    @Test
    void theStateFilesMatchTheirFrozenFixture() throws IOException {
        assertMatchesFixture(SurfaceFixtures.STATE_FILES, SurfaceFixtures.stateFiles(dataDirectory));
    }

    private static void assertMatchesFixture(String fixture, List<String> generated) throws IOException {
        if (Boolean.getBoolean(REGENERATE)) {
            Files.write(Path.of(System.getProperty(SOURCES)).resolve(fixture), generated, StandardCharsets.UTF_8);
            return;
        }
        assertEquals(String.join("\n", SurfaceFixtures.lines(fixture)), String.join("\n", generated),
            fixture + " is a frozen cross-version surface: change it only together with the contract, with -Pmodl.regenerateSurfaceFixtures=true");
    }
}
