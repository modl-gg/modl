package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.mapping.ArchiveIndex;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.retry.RetryPause;
import gg.modl.backend.infrastructure.retry.UntilStored;
import gg.modl.backend.support.MutableClock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class ImportOutcomesTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final Instant NOW = Instant.parse("2026-11-23T00:00:00Z");

    private final ImportStates states = mock(ImportStates.class);
    private final ImportArchiveFiles files = mock(ImportArchiveFiles.class);
    private final ImportNotices notices = mock(ImportNotices.class);
    private final ArchiveSession session = new ArchiveSession();
    private final MutableClock clock = new MutableClock(NOW);
    private final RetryPause pause = (delay, stop) -> clock.advance(delay);
    private final ImportOutcomes outcomes = new ImportOutcomes(states,
        new ConstraintViolations(DatabaseDialect.SQLITE, new DiskFullNotice(mock(OperatorNotice.class), clock)), files, session,
        notices, pause, new UntilStored(pause), clock);

    @Test
    void aFullDiskIsAnnouncedOnceRecordedOnTheJobAndGivenUpAfterTheLimit() {
        ImportJob verifying = ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, NOW).withStatus(ImportStatus.VERIFYING);
        List<ImportJob> recorded = new ArrayList<>();
        when(states.transition(eq(ID), eq(ImportStatus.VERIFYING), any())).thenAnswer(invocation -> {
            UnaryOperator<ImportJob> change = invocation.getArgument(2);
            ImportJob next = change.apply(verifying);
            recorded.add(next);
            return Optional.of(next);
        });
        AtomicInteger attempts = new AtomicInteger();

        outcomes.retryWhileTransient(ID, ImportStatus.VERIFYING, () -> false, () -> {
            attempts.incrementAndGet();
            throw new DatabaseUnavailableException(DatabaseUnavailableException.Reason.DISK_FULL);
        });

        verify(notices, times(1)).waiting(ImportReason.DISK_SPACE, ImportOutcomes.TRANSIENT_LIMIT);
        assertThat(recorded).hasSize(2);
        assertThat(recorded.getFirst().status()).isEqualTo(ImportStatus.VERIFYING);
        assertThat(recorded.getFirst().reason()).isEqualTo(ImportReason.DISK_SPACE);
        assertThat(recorded.getLast().status()).isEqualTo(ImportStatus.FAILED);
        assertThat(recorded.getLast().reason()).isEqualTo(ImportReason.DISK_SPACE);
        assertThat(attempts.get())
            .isEqualTo(Math.toIntExact(ImportOutcomes.TRANSIENT_LIMIT.dividedBy(ImportOutcomes.RETRY_DELAY)) + 1);
        verify(files).delete(ID);
    }

    @Test
    void aPauseForAnUnreadableArchiveCanBeResumedAndReadsTheFileAgain() {
        session.remember(ID, mock(ArchiveIndex.class));
        ImportJob applying = ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, NOW).withStatus(ImportStatus.APPLYING);
        List<ImportJob> recorded = new ArrayList<>();
        when(states.transition(eq(ID), eq(ImportStatus.APPLYING), any())).thenAnswer(invocation -> {
            UnaryOperator<ImportJob> change = invocation.getArgument(2);
            ImportJob next = change.apply(applying);
            recorded.add(next);
            return Optional.of(next);
        });

        outcomes.paused(ID, new ImportFailure(ImportReason.ARCHIVE_CHECKSUM), () -> false);

        assertThat(recorded).hasSize(1);
        ImportJob paused = recorded.getFirst();
        assertThat(paused.status()).isEqualTo(ImportStatus.PAUSED);
        assertThat(paused.reason()).isEqualTo(ImportReason.UNEXPECTED);
        assertThat(paused.canResume()).isTrue();
        assertThat(session.indexFor(ID)).isEmpty();
        verify(notices).paused(paused);
    }

    @Test
    void aMissingArchiveStaysAMissingArchiveAndAFullDiskKeepsTheIndex() {
        assertThat(outcomes.pauseReason(new ImportFailure(ImportReason.ARCHIVE_MISSING))).isEqualTo(ImportReason.ARCHIVE_MISSING);
        assertThat(outcomes.pauseReason(new ImportFailure(ImportReason.ARCHIVE_DAMAGED))).isEqualTo(ImportReason.UNEXPECTED);
        assertThat(outcomes.pauseReason(new OutOfMemoryError())).isEqualTo(ImportReason.UNEXPECTED);

        session.remember(ID, mock(ArchiveIndex.class));
        outcomes.paused(ID, new ImportFailure(ImportReason.DISK_SPACE), () -> false);

        assertThat(session.indexFor(ID)).isPresent();
    }

    @Test
    void anAttemptThatRunsOutOfMemoryFailsTheImport() {
        ImportJob verifying = ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, NOW).withStatus(ImportStatus.VERIFYING);
        List<ImportJob> recorded = new ArrayList<>();
        when(states.transition(eq(ID), eq(ImportStatus.VERIFYING), any())).thenAnswer(invocation -> {
            UnaryOperator<ImportJob> change = invocation.getArgument(2);
            ImportJob next = change.apply(verifying);
            recorded.add(next);
            return Optional.of(next);
        });

        outcomes.retryWhileTransient(ID, ImportStatus.VERIFYING, () -> false, () -> {
            throw new OutOfMemoryError();
        });

        assertThat(recorded).singleElement().satisfies(job -> {
            assertThat(job.status()).isEqualTo(ImportStatus.FAILED);
            assertThat(job.reason()).isEqualTo(ImportReason.UNEXPECTED);
        });
        verify(files).delete(ID);
    }

    @Test
    void reasonsThatAlternateShareOneDeadlineAndOneNotice() {
        ImportJob verifying = ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, NOW).withStatus(ImportStatus.VERIFYING);
        List<ImportJob> recorded = new ArrayList<>();
        when(states.transition(eq(ID), eq(ImportStatus.VERIFYING), any())).thenAnswer(invocation -> {
            UnaryOperator<ImportJob> change = invocation.getArgument(2);
            ImportJob next = change.apply(verifying);
            recorded.add(next);
            return Optional.of(next);
        });
        AtomicInteger attempts = new AtomicInteger();

        outcomes.retryWhileTransient(ID, ImportStatus.VERIFYING, () -> false, () -> {
            boolean diskFull = attempts.getAndIncrement() % 2 == 0;
            throw new DatabaseUnavailableException(diskFull
                ? DatabaseUnavailableException.Reason.DISK_FULL
                : DatabaseUnavailableException.Reason.SHUTTING_DOWN);
        });

        verify(notices, times(1)).waiting(ImportReason.DISK_SPACE, ImportOutcomes.TRANSIENT_LIMIT);
        verify(notices, never()).waiting(eq(ImportReason.DATABASE_UNAVAILABLE), any());
        assertThat(attempts.get())
            .isEqualTo(Math.toIntExact(ImportOutcomes.TRANSIENT_LIMIT.dividedBy(ImportOutcomes.RETRY_DELAY)) + 1);
        assertThat(recorded.getLast().status()).isEqualTo(ImportStatus.FAILED);
        verify(files).delete(ID);
    }
}
