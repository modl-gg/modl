package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.failure.ConstraintViolations;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.failure.DiskFullNotice;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.retry.RetryPause;
import gg.modl.backend.infrastructure.retry.UntilStored;
import gg.modl.backend.player.address.IpHistoryPolicy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportVerifierTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final Instant NOW = Instant.parse("2026-11-23T00:00:00Z");

    @TempDir
    Path directory;

    private final ImportStates states = mock(ImportStates.class);
    private final ImportArchiveFiles files = mock(ImportArchiveFiles.class);
    private final ArchiveSession session = new ArchiveSession();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ImportNotices notices = mock(ImportNotices.class);
    private final RetryPause pause = (delay, stop) -> { };
    private final ImportOutcomes outcomes = new ImportOutcomes(states,
        new ConstraintViolations(DatabaseDialect.SQLITE, new DiskFullNotice(mock(OperatorNotice.class), clock)), files, session,
        notices, pause, new UntilStored(pause), clock);
    private final ImportVerifier verifier = new ImportVerifier(states, files, session, outcomes, new ImportWorker(),
        IpHistoryPolicy.ofDays(365), () -> true, DatabaseDialect.SQLITE, clock);

    @Test
    void anUnavailableDatabaseKeepsTheArchiveAndVerifiesAgain() throws Exception {
        Path archive = new HostedArchiveFixture()
            .line("settings", "{\"_id\":{\"$oid\":\"665f1c2e8b3e4a0012345678\"},\"type\":\"general\",\"data\":{\"serverDisplayName\":\"Old\"},\"version\":1}")
            .write(directory);
        ImportJob verifying = verifyingJob(Files.size(archive));
        stubArchive(archive, true, Files.size(archive));
        when(states.current(ID, ImportStatus.VERIFYING)).thenReturn(Optional.of(verifying));
        AtomicInteger transitions = new AtomicInteger();
        AtomicReference<ImportJob> stored = new AtomicReference<>(verifying);
        when(states.transition(eq(ID), eq(ImportStatus.VERIFYING), any())).thenAnswer(invocation -> {
            if (transitions.getAndIncrement() == 0) {
                throw new DatabaseUnavailableException(DatabaseUnavailableException.Reason.LOCK_LOST);
            }
            UnaryOperator<ImportJob> change = invocation.getArgument(2);
            ImportJob next = change.apply(stored.get());
            stored.set(next);
            return Optional.of(next);
        });

        verifier.verify(ID);

        assertThat(stored.get().status()).isEqualTo(ImportStatus.REVIEW);
        assertThat(session.indexFor(ID)).isPresent();
        verify(files, times(2)).sha256(eq(ID), any(BooleanSupplier.class));
        verify(files, never()).delete(anyString());
    }

    @Test
    void aDamagedArchiveStillFailsAndIsDeleted() {
        ImportJob verifying = verifyingJob(10);
        stubArchive(directory.resolve("missing.zip"), false, 0);
        when(states.current(ID, ImportStatus.VERIFYING)).thenReturn(Optional.of(verifying));
        List<ImportJob> recorded = new ArrayList<>();
        when(states.transition(eq(ID), eq(ImportStatus.VERIFYING), any())).thenAnswer(invocation -> {
            UnaryOperator<ImportJob> change = invocation.getArgument(2);
            ImportJob next = change.apply(verifying);
            recorded.add(next);
            return Optional.of(next);
        });

        verifier.verify(ID);

        assertThat(recorded).singleElement().satisfies(job -> {
            assertThat(job.status()).isEqualTo(ImportStatus.FAILED);
            assertThat(job.reason()).isEqualTo(ImportReason.ARCHIVE_INCOMPLETE);
        });
        verify(files).delete(ID);
    }

    private void stubArchive(Path archive, boolean exists, long size) {
        when(files.exists(ID)).thenReturn(exists);
        when(files.size(ID)).thenReturn(size);
        when(files.sha256(eq(ID), any(BooleanSupplier.class))).thenReturn("0".repeat(64));
        when(files.pathOf(ID)).thenReturn(archive);
    }

    private ImportJob verifyingJob(long sizeBytes) {
        return ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", sizeBytes, null, NOW)
            .withReceivedBytes(sizeBytes)
            .withStatus(ImportStatus.VERIFYING);
    }
}
