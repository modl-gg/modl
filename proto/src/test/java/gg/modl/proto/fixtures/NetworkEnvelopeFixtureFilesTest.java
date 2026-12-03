package gg.modl.proto.fixtures;

import gg.modl.proto.modl.v1.RealtimeEnvelope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkEnvelopeFixtureFilesTest {
    private static final Path COMMITTED_FIXTURES = Paths.get("src/testFixtures/resources/network");

    @Test
    void everyCommittedFixtureParsesAndIsExactlyWhatTheGeneratorWrites() {
        for (NetworkEnvelopeFixtures fixture : NetworkEnvelopeFixtures.values()) {
            RealtimeEnvelope expected = NetworkEnvelopeFixtureMessages.of(fixture);
            assertEquals(expected, fixture.envelope(), fixture.fileName());
            assertArrayEquals(expected.toByteArray(), fixture.bytes(),
                    fixture.fileName() + " differs from NetworkEnvelopeFixtureMessages; run ./gradlew :proto:regenerateNetworkFixtures "
                            + "only for a deliberate contract change");
        }
    }

    @Test
    void theCommittedFixtureDirectoryHoldsExactlyTheCurrentFixtures() throws IOException {
        assertTrue(Files.isDirectory(COMMITTED_FIXTURES), COMMITTED_FIXTURES.toAbsolutePath().toString());
        assertEquals(NetworkEnvelopeFixtureGenerator.fixtureFileNames(), fileNames(COMMITTED_FIXTURES),
                "run ./gradlew :proto:regenerateNetworkFixtures to remove fixtures that no longer exist");
    }

    @Test
    void theGeneratorWritesOneFilePerFixtureAndRemovesStaleOnes(@TempDir Path directory) throws IOException {
        Path stale = directory.resolve("stale" + NetworkEnvelopeFixtures.EXTENSION);
        Path unrelated = directory.resolve("notes.txt");
        Files.write(stale, new byte[] {1});
        Files.write(unrelated, new byte[] {1});

        NetworkEnvelopeFixtureGenerator.main(new String[] {directory.toString()});

        for (NetworkEnvelopeFixtures fixture : NetworkEnvelopeFixtures.values()) {
            assertArrayEquals(fixture.bytes(), Files.readAllBytes(directory.resolve(fixture.fileName())), fixture.fileName());
        }
        assertFalse(Files.exists(stale));
        assertTrue(Files.exists(unrelated));
        assertEquals(NetworkEnvelopeFixtureGenerator.fixtureFileNames(), fileNames(directory));
    }

    @Test
    void aMemberReportsACountWhileACoreReportsItsPlayers() {
        assertNotEquals(NetworkEnvelopeFixtures.CORE_HOSTED_PLAYERS.envelope(), NetworkEnvelopeFixtures.MEMBER_HOSTED_PLAYERS.envelope());
        assertEquals(0, NetworkEnvelopeFixtures.MEMBER_HOSTED_PLAYERS.envelope().getHostedPlayers().getJoinedUuidsCount());
    }

    private static Set<String> fileNames(Path directory) throws IOException {
        Set<String> names = new HashSet<>();
        for (Path file : NetworkEnvelopeFixtureGenerator.fixtureFiles(directory)) names.add(file.getFileName().toString());
        return names;
    }
}
