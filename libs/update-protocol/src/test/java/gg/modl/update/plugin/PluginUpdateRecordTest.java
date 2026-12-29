package gg.modl.update.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.state.PluginUpdateFiles;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PluginUpdateRecordTest {
    private static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");
    private static final ReleaseVersion OLD = ReleaseVersion.parse("3.0.0");
    private static final ReleaseVersion NEW = ReleaseVersion.parse("3.1.0");
    private static final PluginUpdateTarget TARGET = new PluginUpdateTarget(NEW, true, 4);

    @TempDir
    Path directory;
    private UpdateFiles updateFiles;
    private PluginUpdateFiles files;

    @BeforeEach
    void open() {
        updateFiles = new UpdateFiles(directory);
        files = new PluginUpdateFiles(updateFiles);
    }

    @Test
    void aStartWithoutAnUpdateWritesNothing() throws IOException {
        assertEquals(PluginStart.Event.NOTHING_PENDING, files.recordStart(OLD, NOW).event());
        assertFalse(Files.exists(updateFiles.pluginUpdateFile()));
    }

    @Test
    void aStagedUpdateWaitsAcrossRestarts() throws IOException {
        stage();

        assertEquals(PluginStart.Event.WAITING, files.recordStart(OLD, NOW).event());
        assertEquals(PluginStart.Event.WAITING, files.recordStart(OLD, NOW).event());
        assertEquals(PluginUpdateStage.STAGED, current().stage());
        assertEquals(new HashSet<ReleaseVersion>(Arrays.asList(OLD, NEW)), files.read().versionsInUse());
    }

    @Test
    void aFileTheServerKeepsPuttingBackIsRefusedAfterThreePlacements() throws IOException {
        stage();
        for (int placement = 1; placement < PluginUpdate.MAX_PLACEMENTS; placement++) {
            files.changeCurrent(PluginUpdate::placed);
            assertEquals(PluginStart.Event.WAITING, files.recordStart(OLD, NOW).event());
        }
        files.changeCurrent(PluginUpdate::placed);

        PluginStart start = files.recordStart(OLD, NOW);

        assertEquals(PluginStart.Event.PUT_BACK, start.event());
        assertRefused(PluginUpdateProblem.JAR_PUT_BACK, null);
    }

    @Test
    void aPlacementThatDidNotHappenIsNotCounted() throws IOException {
        stage();
        for (int i = 0; i < 10; i++) {
            files.changeCurrent(PluginUpdate::placed);
            files.changeCurrent(PluginUpdate::notPlaced);
        }

        assertEquals(0, current().placements());
        assertEquals(PluginUpdateStage.STAGED, current().stage());
    }

    @Test
    void aVersionThatKeepsStoppingIsFoundOnItsFourthStart() throws IOException {
        stage();
        files.changeCurrent(PluginUpdate::placed);

        for (int start = 1; start <= PluginUpdate.MAX_STARTS; start++) {
            assertEquals(PluginStart.Event.UPDATED, files.recordStart(NEW, NOW).event());
        }
        assertEquals(PluginStart.Event.KEEPS_STOPPING, files.recordStart(NEW, NOW).event());
    }

    @Test
    void aVersionThatStartedOnceIsCountedFromTheBeginning() throws IOException {
        stage();
        files.changeCurrent(PluginUpdate::placed);
        for (int start = 0; start < 10; start++) {
            assertEquals(PluginStart.Event.UPDATED, files.recordStart(NEW, NOW).event());
            files.changeCurrent(PluginUpdate::started);
        }
    }

    @Test
    void theReturnToThePreviousVersionKeepsItsReason() throws IOException {
        stage();
        files.changeCurrent(PluginUpdate::placed);
        files.recordStart(NEW, NOW);
        files.changeCurrent(update -> update.returning(PluginUpdateProblem.START_FAILED, "no database"));

        PluginStart start = files.recordStart(OLD, NOW);

        assertEquals(PluginStart.Event.RETURNED, start.event());
        assertRefused(PluginUpdateProblem.START_FAILED, "no database");
    }

    @Test
    void aReturnTheServerDidNotPickUpLetsTheNewVersionTryAgain() throws IOException {
        stage();
        files.changeCurrent(PluginUpdate::placed);
        files.recordStart(NEW, NOW);
        files.changeCurrent(update -> update.returning(PluginUpdateProblem.START_FAILED, "no database"));

        assertEquals(PluginStart.Event.UPDATED, files.recordStart(NEW, NOW).event());
        assertEquals(2, current().starts());
    }

    @Test
    void thePreviousFilePutBackByHandIsNotReplacedAgain() throws IOException {
        stage();
        files.changeCurrent(PluginUpdate::placed);
        files.recordStart(NEW, NOW);
        files.changeCurrent(PluginUpdate::started);

        assertEquals(PluginStart.Event.PUT_BACK, files.recordStart(OLD, NOW).event());
        assertTrue(refused().refuses(TARGET));
        assertFalse(refused().refuses(new PluginUpdateTarget(NEW, true, 5)));
        assertFalse(refused().refuses(new PluginUpdateTarget(ReleaseVersion.parse("3.1.1"), true, 4)));
    }

    @Test
    void anotherVersionInstalledByHandEndsTheUpdate() throws IOException {
        stage();

        assertEquals(PluginStart.Event.REPLACED_BY_HAND, files.recordStart(ReleaseVersion.parse("3.0.5"), NOW).event());
        assertNull(files.read().current());
        assertFalse(Files.exists(updateFiles.pluginUpdateFile()));
    }

    @Test
    void aRefusalEndsOnceThatVersionRuns() throws IOException {
        stage();
        files.changeCurrent(update -> update.returning(PluginUpdateProblem.START_FAILED, "no database"));
        files.recordStart(OLD, NOW);

        files.recordStart(NEW, NOW);

        assertNull(files.read().refused());
    }

    @Test
    void aNewerModlsFieldsAndStagesSurviveAndEndSafely() throws IOException {
        write("{\"format\":1,\"later\":true,\"current\":{\"from\":\"3.0.0\",\"to\":\"3.1.0\",\"attempt\":4,\"stage\":\"POLISHING\","
            + "\"placements\":1,\"starts\":1,\"createdAt\":\"2026-12-27T12:00:00Z\",\"extra\":[1]}}");

        assertEquals(PluginUpdateStage.UNKNOWN, current().stage());
        assertEquals(PluginStart.Event.UPDATED, files.recordStart(NEW, NOW).event());
        String kept = new String(Files.readAllBytes(updateFiles.pluginUpdateFile()), StandardCharsets.UTF_8);
        assertTrue(kept.contains("\"later\":true") && kept.contains("\"extra\":[1]"), kept);
    }

    @Test
    void anUnknownStageOnThePreviousVersionIsDropped() throws IOException {
        write("{\"format\":1,\"current\":{\"from\":\"3.0.0\",\"to\":\"3.1.0\",\"attempt\":4,\"stage\":\"POLISHING\","
            + "\"placements\":1,\"starts\":1,\"createdAt\":\"2026-12-27T12:00:00Z\"}}");

        assertEquals(PluginStart.Event.REPLACED_BY_HAND, files.recordStart(OLD, NOW).event());
        assertNull(files.read().current());
    }

    @Test
    void aDamagedRecordIsReportedAndCanBeDiscarded() throws IOException {
        write("{\"format\":1,\"current\":");

        assertThrows(UpdateStateException.class, files::read);
        assertTrue(files.discardDamaged());
        assertEquals(PluginUpdateRecord.EMPTY, files.read());
    }

    @Test
    void theRecordOfANewerFormatIsKept() throws IOException {
        write("{\"format\":2,\"plan\":[]}");

        assertThrows(UpdateStateException.class, files::read);
        assertFalse(files.discardDamaged());
        assertTrue(Files.exists(updateFiles.pluginUpdateFile()));
    }

    @Test
    void aFilePutBackLongAfterTheUpdateIsNotReplacedAgain() throws IOException {
        accept(OLD, TARGET);
        assertEquals(PluginStart.Event.NOTHING_PENDING, files.recordStart(NEW, NOW).event());

        assertEquals(PluginStart.Event.PUT_BACK, files.recordStart(OLD, NOW).event());
        assertRefused(PluginUpdateProblem.JAR_PUT_BACK, null);
        assertNull(files.read().accepted());
        assertEquals(PluginStart.Event.NOTHING_PENDING, files.recordStart(OLD, NOW).event());
    }

    @Test
    void aFilePutBackWhileTheNextUpdateWaitsIsNoticedToo() throws IOException {
        accept(OLD, TARGET);
        ReleaseVersion later = ReleaseVersion.parse("3.1.1");
        files.change(record -> record.with(PluginUpdate.staged(NEW, new PluginUpdateTarget(later, true, 4), NOW).placed()));

        assertEquals(PluginStart.Event.PUT_BACK, files.recordStart(OLD, NOW).event());
        assertNull(files.read().current());
        assertFalse(refused().refuses(new PluginUpdateTarget(later, true, 4)));
    }

    @Test
    void anotherVersionInstalledByHandEndsTheMemoryOfTheLastUpdate() throws IOException {
        accept(OLD, TARGET);

        assertEquals(PluginStart.Event.NOTHING_PENDING, files.recordStart(ReleaseVersion.parse("3.2.0"), NOW).event());
        assertFalse(Files.exists(updateFiles.pluginUpdateFile()));
    }

    @Test
    void aPlacementThatAlwaysFailsEndsUntilTheNextAttempt() throws IOException {
        stage();
        for (int stop = 1; stop <= PluginUpdate.MAX_PLACEMENTS; stop++) {
            assertFalse(current().cannotBePlaced());
            files.changeCurrent(PluginUpdate::placed);
            files.changeCurrent(update -> update.placementFailed(PluginUpdateProblem.NOT_WRITABLE, "busy"));
            assertEquals(PluginStart.Event.WAITING, files.recordStart(OLD, NOW).event());
        }

        assertTrue(current().cannotBePlaced());
        assertEquals("busy", current().failure());
        assertFalse(files.changeCurrent(update -> update.forAttempt(5)).cannotBePlaced());
    }

    private void accept(ReleaseVersion from, PluginUpdateTarget target) throws IOException {
        files.change(record -> record.accepting(PluginUpdate.staged(from, target, NOW), NOW));
    }

    private void stage() throws IOException {
        files.change(record -> record.with(PluginUpdate.staged(OLD, TARGET, NOW)));
    }

    private PluginUpdate current() throws IOException {
        PluginUpdate current = files.read().current();
        assertNotNull(current);
        return current;
    }

    private RefusedPluginVersion refused() throws IOException {
        RefusedPluginVersion refused = files.read().refused();
        assertNotNull(refused);
        return refused;
    }

    private void assertRefused(PluginUpdateProblem problem, String reason) throws IOException {
        assertNull(files.read().current());
        assertEquals(problem, refused().problem());
        assertEquals(reason, refused().reason());
        assertTrue(refused().refuses(TARGET));
    }

    private void write(String json) throws IOException {
        Files.createDirectories(updateFiles.root());
        Files.write(updateFiles.pluginUpdateFile(), json.getBytes(StandardCharsets.UTF_8));
    }
}
