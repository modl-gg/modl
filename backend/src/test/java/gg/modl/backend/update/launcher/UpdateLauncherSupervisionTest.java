package gg.modl.backend.update.launcher;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.update.JacksonJsonMaps;
import gg.modl.update.ArtifactKind;
import gg.modl.update.ReleaseKeys;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.TransactionKind;
import gg.modl.update.UpdateFiles;
import gg.modl.update.UpdatePhase;
import gg.modl.update.UpdateTransaction;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateLauncherSupervisionTest {
    private static final ReleaseVersion BASE = ReleaseVersion.parse("3.0.0");
    private static final ReleaseVersion TARGET = ReleaseVersion.parse("3.0.1");

    @TempDir
    Path temp;

    @Test
    void aTimedOutAttemptThatMayRollBackRecordsTheTimeoutAndRollsBack() throws Exception {
        UpdateFiles files = new UpdateFiles(temp, JacksonJsonMaps.INSTANCE);
        UpdateTransaction attempt = attempt(files, UpdatePhase.STARTING).schemaChanged(false).build();
        files.writePending(attempt);

        boolean rolledBack = launcher(files).rollBackUnfinished(attempt, true);

        UpdateTransaction recorded = files.readPending();
        assertThat(rolledBack).isTrue();
        assertThat(recorded.phase()).isEqualTo(UpdatePhase.ROLLBACK);
        assertThat(recorded.failure()).isEqualTo(UpdateLauncher.TIMED_OUT_REASON);
        assertThat(recorded.exhaustedAttempts()).isTrue();
    }

    @Test
    void aTimedOutAttemptThatMayNotRollBackStillRecordsTheTimeout() throws Exception {
        UpdateFiles files = new UpdateFiles(temp, JacksonJsonMaps.INSTANCE);
        UpdateTransaction attempt = attempt(files, UpdatePhase.MIGRATING).build();
        files.writePending(attempt);

        boolean rolledBack = launcher(files).rollBackUnfinished(attempt, true);

        UpdateTransaction recorded = files.readPending();
        assertThat(rolledBack).isFalse();
        assertThat(recorded.phase()).isEqualTo(UpdatePhase.MIGRATING);
        assertThat(recorded.failure()).isEqualTo(UpdateLauncher.TIMED_OUT_REASON);
        assertThat(recorded.exhaustedAttempts()).isTrue();
    }

    @Test
    void aCrashedAttemptRollsBackWithoutATimeout() throws Exception {
        UpdateFiles files = new UpdateFiles(temp, JacksonJsonMaps.INSTANCE);
        UpdateTransaction attempt = attempt(files, UpdatePhase.STARTING).schemaChanged(false).build();
        files.writePending(attempt);

        boolean rolledBack = launcher(files).rollBackUnfinished(attempt, false);

        UpdateTransaction recorded = files.readPending();
        assertThat(rolledBack).isTrue();
        assertThat(recorded.phase()).isEqualTo(UpdatePhase.ROLLBACK);
        assertThat(recorded.failure()).isNull();
        assertThat(recorded.exhaustedAttempts()).isFalse();
    }

    private static UpdateTransaction.Builder attempt(UpdateFiles files, UpdatePhase phase) {
        return UpdateTransaction.builder("attempt", TransactionKind.JAR, BASE, TARGET, Instant.EPOCH)
            .managed(true)
            .toArtifact(files.relativeArtifact(TARGET, ArtifactKind.SERVER))
            .phase(phase)
            .attempts(1);
    }

    private UpdateLauncher launcher(UpdateFiles files) {
        PrintStream out = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        return new UpdateLauncher(files, BASE, ReleaseKeys.parse(""), temp.resolve("modl-server-3.0.0.jar"), out);
    }
}
