package gg.modl.minecraft.core.embedded;

import gg.modl.backend.embedded.EmbeddedServer;
import gg.modl.minecraft.core.connection.config.EmbeddedSettings;
import gg.modl.minecraft.core.embedded.payload.MavenCentralDownloader;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.release.ReleaseKeys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedBackendAssemblyTest {
    private static final long START_SECONDS = 30;

    @TempDir
    Path temp;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final List<PanelRestartReason> restarts = new CopyOnWriteArrayList<>();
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
    void withReleaseKeysTheHostManagesUpdatesAndNamesThePinAndItsKeys() throws Exception {
        Map<String, Object> inputs = releases.assembly(settings).host(restarts::add).contractInputs();

        assertEquals(EmbeddedReleases.PLUGIN.toString(), inputs.get(EmbeddedHostContract.Key.HOST_VERSION.wireName()));
        assertEquals(new ArrayList<>(new TreeSet<>(releases.keys().keyIds())), inputs.get(EmbeddedHostContract.Key.HOST_KEY_IDS.wireName()));
        assertTrue(inputs.containsKey(EmbeddedHostContract.Key.UPDATE_PREPARE.wireName()));
        assertTrue(inputs.containsKey(EmbeddedHostContract.Key.UPDATE_RESTART.wireName()));
    }

    @Test
    void withoutReleaseKeysTheHostOffersNoUpdates() throws Exception {
        Map<String, Object> inputs = releases.assembly(settings, Collections.<String, String>emptyMap(), ReleaseKeys.parse(""),
                MavenCentralDownloader.create(logger)).host(restarts::add).contractInputs();

        assertFalse(inputs.containsKey(EmbeddedHostContract.Key.UPDATE_PREPARE.wireName()));
        assertFalse(inputs.containsKey(EmbeddedHostContract.Key.UPDATE_RESTART.wireName()));
        assertTrue(inputs.containsKey(EmbeddedHostContract.Key.PANEL_RESTART.wireName()));
    }

    @Test
    void thePanelRestartAsksForADatabaseMoveRestart() throws Exception {
        Map<String, Object> inputs = releases.assembly(settings).host(restarts::add).contractInputs();

        ((Runnable) inputs.get(EmbeddedHostContract.Key.PANEL_RESTART.wireName())).run();

        assertEquals(Collections.singletonList(PanelRestartReason.DATABASE_MOVE), restarts);
    }

    @Test
    void everyLaunchSharesOneProgressOneKeyAndTheServerLog() throws Exception {
        EmbeddedBackendAssembly assembly = releases.assembly(settings);

        EmbeddedServerHandle first = assembly.launch(restarts::add).get(START_SECONDS, TimeUnit.SECONDS);
        assertTrue(first.close());
        EmbeddedServerHandle second = assembly.launch(restarts::add).get(START_SECONDS, TimeUnit.SECONDS);

        assertEquals(first.endpoint(), second.endpoint());
        assertEquals(EmbeddedServer.PROGRESS_BUDGET_SECONDS, assembly.progress().since(assembly.progress().nowNanos()).windowSeconds());
        assertEquals(releases.paths().serverLog(), assembly.serverLog());
        second.close();
        assembly.shutdown();
    }
}
