package gg.modl.update.state;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.release.KeyRevocations;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StateFileRewriteTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final ReleaseVersion FROM = ReleaseVersion.parse("3.0.0");
    private static final ReleaseVersion TO = ReleaseVersion.parse("3.0.1");
    private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String LATER_FIELD = "\"addedLater\":{\"any\":[1,2]}";
    private static final String LATER_HEARTBEAT_FIELD = "\"pulse\":7";

    @TempDir
    Path dataDirectory;

    @Test
    void everyPendingTransitionKeepsTheFieldsOfANewerWriter() throws Exception {
        Map<String, UnaryOperator<UpdateTransaction>> transitions = new LinkedHashMap<>();
        transitions.put("nextAttempt", UpdateTransaction::nextAttempt);
        transitions.put("backingUp", UpdateTransaction::backingUp);
        transitions.put("migrating", pending -> pending.migrating(true));
        transitions.put("migrating with a backup", pending -> pending.migrating(true, "pre-update-1.zip", HASH));
        transitions.put("starting", UpdateTransaction::starting);
        transitions.put("rollingBack", UpdateTransaction::rollingBack);
        transitions.put("timedOut", pending -> pending.timedOut(NOW, "stalled"));
        transitions.put("failed", pending -> pending.failed("did not start"));
        transitions.put("adopted", pending -> pending.adopted("database-2", false));
        for (Map.Entry<String, UnaryOperator<UpdateTransaction>> transition : transitions.entrySet()) {
            UpdateFiles files = new UpdateFiles(dataDirectory.resolve(transition.getKey()));
            files.writePending(staged().withHeartbeat(Heartbeat.at(NOW, 60)));
            addLaterFields(files.pendingFile());

            files.writePending(transition.getValue().apply(files.readPending()));

            String rewritten = text(files.pendingFile());
            assertTrue(rewritten.contains(LATER_FIELD), transition.getKey() + ": " + rewritten);
            if (!transition.getKey().equals("nextAttempt") && !transition.getKey().equals("rollingBack")) {
                assertTrue(rewritten.contains(LATER_HEARTBEAT_FIELD), transition.getKey() + ": " + rewritten);
            }
        }
    }

    @Test
    void aReplacementRecordDoesNotInheritTheFieldsOfTheAttemptItReplaces() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        files.writePending(staged().withHeartbeat(Heartbeat.at(NOW, 60)));
        addLaterFields(files.pendingFile());

        files.writePending(UpdateTransaction.replacing(files.readPending(), "replacement", ReleaseVersion.parse("3.0.2"), NOW,
            "database-1"));

        String rewritten = text(files.pendingFile());
        assertTrue(rewritten.contains("\"id\":\"replacement\""), rewritten);
        assertFalse(rewritten.contains(LATER_FIELD), rewritten);
        assertFalse(rewritten.contains(LATER_HEARTBEAT_FIELD), rewritten);
    }

    @Test
    void theLockedPendingRewritesKeepTheFieldsOfANewerWriter() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        files.writePending(staged().withHeartbeat(Heartbeat.at(NOW, 60)));
        addLaterFields(files.pendingFile());

        files.updatePending("t", UpdateTransaction::backingUp);
        files.replacePending(files.readPending().migrating(false));

        String rewritten = text(files.pendingFile());
        assertTrue(rewritten.contains(LATER_FIELD), rewritten);
        assertTrue(rewritten.contains(LATER_HEARTBEAT_FIELD), rewritten);
    }

    @Test
    void aCommittedUpdateOfANewerWriterSurvivesARewrite() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        files.writeCommitted(CommittedUpdate.of(staged(), NOW));
        Path committed = files.committedFile();
        Files.write(committed, text(committed).replace("\"kind\":\"JAR\"", "\"kind\":\"SIDECAR\"").getBytes(StandardCharsets.UTF_8));
        addLaterFields(committed);

        CommittedUpdate read = files.readCommitted();
        files.writeCommitted(read);

        String rewritten = text(committed);
        assertEquals(TransactionKind.OTHER, read.kind());
        assertTrue(rewritten.contains("\"kind\":\"SIDECAR\""), rewritten);
        assertTrue(rewritten.contains(LATER_FIELD), rewritten);
    }

    @Test
    void aFailureOfANewerWriterSurvivesARewriteAndTheSameStrandedOutcomeIsNotRewritten() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction stranded = staged().nextAttempt().migrating(true).failed("did not start");
        files.recordStranded(stranded, NOW);
        addLaterFields(files.lastFailureFile());

        files.writeLastFailure(files.readLastFailure());
        assertTrue(text(files.lastFailureFile()).contains(LATER_FIELD));
        byte[] before = Files.readAllBytes(files.lastFailureFile());

        files.recordStranded(stranded, NOW.plusSeconds(60));

        assertArrayEquals(before, Files.readAllBytes(files.lastFailureFile()));
        FailedUpdate recorded = files.readLastFailure();
        assertEquals(NOW, recorded.failedAt());
        assertEquals("did not start", recorded.reason());
        assertEquals(false, recorded.restored());
    }

    @Test
    void revokedKeysOfANewerWriterKeepTheirFieldsWhenAKeyIsAdded() throws Exception {
        UpdateFiles files = new UpdateFiles(dataDirectory);
        files.recordRevokedKeys(KeyRevocations.of(Collections.singletonMap("0123456789abcdef", Collections.singleton("aaaaaaaaaaaaaaaa"))));
        Path revoked = files.root().resolve(UpdateFiles.REVOKED_KEYS);
        addLaterFields(revoked);

        files.recordRevokedKeys(KeyRevocations.of(Collections.singletonMap("fedcba9876543210", Collections.singleton("aaaaaaaaaaaaaaaa"))));

        String rewritten = text(revoked);
        assertTrue(rewritten.contains(LATER_FIELD), rewritten);
        assertEquals(2, files.readRevokedKeys().keys().size());
    }

    private static UpdateTransaction staged() {
        return UpdateTransaction.builder("t", TransactionKind.JAR, FROM, TO, NOW)
            .toArtifact("versions/3.0.1/modl-server-3.0.1.jar").databaseId("database-1").build();
    }

    private static void addLaterFields(Path file) throws IOException {
        String later = text(file).replaceFirst("\\{", "{" + LATER_FIELD + ",")
            .replace("\"heartbeat\":{", "\"heartbeat\":{" + LATER_HEARTBEAT_FIELD + ",");
        Files.write(file, later.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
