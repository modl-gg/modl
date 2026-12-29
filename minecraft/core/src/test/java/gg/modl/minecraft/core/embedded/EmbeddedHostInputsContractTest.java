package gg.modl.minecraft.core.embedded;

import gg.modl.backend.embedded.EmbeddedServer;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.update.SurfaceFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedHostInputsContractTest {
    private static final long START_SECONDS = 30;
    private static final String INPUT = "in";
    private static final String REQUIRED = "required";
    private static final PanelRestarts NO_RESTARTS = reason -> { };

    @TempDir
    Path temp;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private EmbeddedReleases releases;
    private EmbeddedSettings settings;

    @BeforeEach
    void dropInTheBasePayload() throws IOException {
        releases = new EmbeddedReleases(temp.resolve("work"), EmbeddedServerPaths.forPluginDataFolder(temp.resolve("modl")), logger);
        releases.dropInBase();
        settings = EmbeddedSettings.builder().port(EmbeddedServerHostTest.freePort()).bindAddress("127.0.0.1").build();
    }

    @AfterEach
    void clearFakeServerState() throws IOException {
        releases.close();
        System.clearProperty(EmbeddedServer.CLOSED_PROPERTY);
        System.clearProperty(EmbeddedServer.INTERNAL_KEY_PROPERTY);
        System.clearProperty(EmbeddedServer.STARTING_PROPERTY);
        System.clearProperty(EmbeddedServer.INPUT_KEYS_PROPERTY);
    }

    @Test
    void theFixtureDescribesTheCodeItPins() {
        assertEquals(SurfaceFixtures.embeddedHostContract(), SurfaceFixtures.lines(SurfaceFixtures.EMBEDDED_HOST_CONTRACT));
    }

    @Test
    void theInputsTheHostBuildsAreExactlyTheOnesTheContractDescribes() throws Exception {
        Map<String, Object> inputs = releases.assembly(settings).host(NO_RESTARTS).contractInputs();
        TreeSet<String> described = new TreeSet<>();

        for (String line : SurfaceFixtures.lines(SurfaceFixtures.EMBEDDED_HOST_CONTRACT)) {
            String[] fields = line.split(" ");
            if (!INPUT.equals(fields[0])) continue;
            String name = fields[1];
            described.add(name);
            Object value = inputs.get(name);
            assertTrue(value != null || !REQUIRED.equals(fields[3]), name + " is required");
            if (value != null) {
                Class<?> type = Class.forName(fields[2]);
                assertTrue(type.isInstance(value), name + " is a " + value.getClass().getName() + ", not a " + type.getName());
            }
        }

        assertEquals(described, new TreeSet<>(inputs.keySet()));
    }

    @Test
    void theServerReceivesTheDescribedInputs() throws Exception {
        TreeSet<String> described = new TreeSet<>();
        for (String line : SurfaceFixtures.lines(SurfaceFixtures.EMBEDDED_HOST_CONTRACT)) {
            String[] fields = line.split(" ");
            if (INPUT.equals(fields[0])) described.add(fields[1]);
        }

        releases.assembly(settings).launch(NO_RESTARTS).get(START_SECONDS, TimeUnit.SECONDS).close();

        assertEquals(String.join(",", described), System.getProperty(EmbeddedServer.INPUT_KEYS_PROPERTY));
    }
}
