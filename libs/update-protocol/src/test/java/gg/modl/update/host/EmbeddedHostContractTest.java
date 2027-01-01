package gg.modl.update.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.SurfaceFixtures;
import gg.modl.update.version.ReleaseVersion;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class EmbeddedHostContractTest {
    @Test
    void theContractMatchesItsFrozenFixture() {
        assertEquals(SurfaceFixtures.lines(SurfaceFixtures.EMBEDDED_HOST_CONTRACT), SurfaceFixtures.embeddedHostContract());
    }

    @Test
    void inputsRoundTripThroughTheMap() {
        AtomicLong budget = new AtomicLong();
        Runnable restart = () -> { };
        EmbeddedHostContract.Inputs written = EmbeddedHostContract.Inputs.builder(Map.of("MODL_PORT", "8080"), (logger, line) -> { },
                budget::set, ReleaseVersion.parse("3.0.1"), List.of("94731ab187c48467"))
            .updates(version -> CompletableFuture.completedFuture(null), restart)
            .build();

        EmbeddedHostContract.Inputs read = EmbeddedHostContract.Inputs.read(written.toMap());

        assertEquals(Map.of("MODL_PORT", "8080"), read.properties());
        assertEquals(ReleaseVersion.parse("3.0.1"), read.hostVersion());
        assertEquals(List.of("94731ab187c48467"), read.hostKeyIds());
        assertTrue(read.managesUpdates());
        assertNull(read.panelRestart());
        read.progress().accept(90);
        assertEquals(90, budget.get());
    }

    @Test
    void replacingTheProgressKeepsEveryOtherInput() {
        AtomicLong budget = new AtomicLong();
        Map<String, Object> given = EmbeddedHostContract.Inputs.builder(Map.of("MODL_PORT", "8080"), (logger, line) -> { }, value -> { },
                ReleaseVersion.parse("3.0.1"), List.of("94731ab187c48467"))
            .updates(version -> CompletableFuture.completedFuture(null), () -> { })
            .panelRestart(() -> { })
            .build().toMap();

        Map<String, Object> replaced = new HashMap<>(EmbeddedHostContract.Inputs.read(given).withProgress(budget::set).toMap());

        EmbeddedHostContract.Inputs.read(replaced).progress().accept(90);
        assertEquals(90, budget.get());
        replaced.put("progress", given.get("progress"));
        assertEquals(given, replaced);
    }

    @Test
    void aMissingRequiredInputIsNamed() {
        Map<String, Object> input = new HashMap<>(EmbeddedHostContract.Inputs.builder(Map.of(), (logger, line) -> { }, value -> { },
            ReleaseVersion.parse("3.0.1"), List.of()).build().toMap());
        input.remove("progress");
        input.put("logSink", "not a sink");

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> EmbeddedHostContract.Inputs.read(input));

        assertTrue(failure.getMessage().contains("logSink"), failure.getMessage());
        assertTrue(failure.getMessage().contains("progress"), failure.getMessage());
    }

    @Test
    void unknownInputsAreIgnoredAndOptionalOnesAreReadByPresence() {
        Map<String, Object> input = new HashMap<>(EmbeddedHostContract.Inputs.builder(Map.of(), (logger, line) -> { }, value -> { },
            ReleaseVersion.parse("3.0.1"), List.of()).build().toMap());
        input.put("addedLater", new Object());

        EmbeddedHostContract.Inputs read = EmbeddedHostContract.Inputs.read(input);

        assertFalse(read.managesUpdates());
    }

    @Test
    void outputsRoundTripAndNameWhatIsMissing() {
        EmbeddedHostContract.Outputs outputs = new EmbeddedHostContract.Outputs("http://127.0.0.1:8080", "http://127.0.0.1:50123", "https://panel.example",
            "3.0.1", true);

        assertEquals("https://panel.example", EmbeddedHostContract.Outputs.read(outputs.toMap()).publicUrl());
        assertTrue(EmbeddedHostContract.Outputs.read(outputs.toMap()).movingDatabase());
        assertEquals(Optional.of("http://127.0.0.1:50123"), EmbeddedHostContract.Outputs.read(outputs.toMap()).pluginUrl());
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
            () -> EmbeddedHostContract.Outputs.read(Map.of("version", "3.0.1")));
        assertTrue(failure.getMessage().contains("localUrl"), failure.getMessage());
    }

    @Test
    void aPanelThatDoesNotReportADatabaseMoveIsNotMoving() {
        Map<String, String> older = new HashMap<>(new EmbeddedHostContract.Outputs("http://127.0.0.1:8080", "http://127.0.0.1:50123", "https://panel.example",
            "3.0.1", true).toMap());
        older.remove("movingDatabase");

        assertFalse(EmbeddedHostContract.Outputs.read(older).movingDatabase());
    }

    @Test
    void aPanelWithoutAPortForThePluginReportsNone() {
        Map<String, String> older = Map.of("localUrl", "http://127.0.0.1:8080", "publicUrl", "https://panel.example", "version", "3.0.0");

        assertEquals(Optional.empty(), EmbeddedHostContract.Outputs.read(older).pluginUrl());
    }
}
