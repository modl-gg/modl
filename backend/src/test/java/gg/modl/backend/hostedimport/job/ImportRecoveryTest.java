package gg.modl.backend.hostedimport.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles.StoredArchive;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository.StoredJob;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.support.ImmediateUnitOfWork;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class ImportRecoveryTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final Instant NOW = Instant.parse("2026-11-23T00:00:00Z");

    private final ImportStates states = mock(ImportStates.class);
    private final HostedImportStateRepository stateRepository = mock(HostedImportStateRepository.class);
    private final ImportArchiveFiles files = mock(ImportArchiveFiles.class);
    private final ImportWorker worker = mock(ImportWorker.class);
    private final ArchiveSession session = mock(ArchiveSession.class);
    private final ScheduledDatabaseJobs databaseJobs = mock(ScheduledDatabaseJobs.class);
    private final ImportRecovery recovery = new ImportRecovery(states, stateRepository, files, worker,
        mock(ImportVerifier.class), mock(ImportApplier.class), session, databaseJobs, new ImmediateUnitOfWork(),
        Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void runScheduledJobsAtOnce() {
        when(databaseJobs.run(anyString(), any())).thenAnswer(invocation -> {
            Runnable job = invocation.getArgument(1);
            job.run();
            return true;
        });
    }

    @Test
    void anExpiredImportThatStillMatchesIsCancelledDeletedAndForgotten() {
        ImportJob expired = reviewJob();
        when(states.current()).thenReturn(Optional.of(expired));
        when(stateRepository.find()).thenReturn(Optional.of(new StoredJob(expired, 3)));

        recovery.expireUnconfirmed();

        verify(stateRepository).deleteAll();
        verify(worker).cancel(ID);
        verify(files).delete(ID);
        verify(session).forget();
    }

    @Test
    void anExpiredImportThatChangedBeforeTheUnitIsLeftAlone() {
        ImportJob expired = reviewJob();
        when(states.current()).thenReturn(Optional.of(expired));
        when(stateRepository.find()).thenReturn(Optional.of(new StoredJob(expired.withStatus(ImportStatus.APPLYING), 4)));

        recovery.expireUnconfirmed();

        verify(stateRepository, never()).deleteAll();
        verify(worker, never()).cancel(anyString());
        verify(files, never()).delete(anyString());
        verify(session, never()).forget();
    }

    @Test
    void aForeignArchiveThatCannotBeDeletedDoesNotStopTheRecovery() {
        String foreign = "bbbbbbbb-0a53-4b8e-9d1c-0c8f0f0d2a11";
        ImportJob receiving = receivingJob();
        when(states.current()).thenReturn(Optional.of(receiving));
        when(files.archives()).thenReturn(List.of(new StoredArchive(foreign, NOW), new StoredArchive(ID, NOW)));
        when(files.pathOf(anyString())).thenAnswer(invocation -> Path.of(invocation.getArgument(0, String.class) + ".zip"));
        doThrow(new UncheckedIOException(new IOException("busy"))).when(files).delete(foreign);
        when(files.exists(ID)).thenReturn(true);
        when(files.size(ID)).thenReturn(10L);

        recovery.recover();

        verify(files).delete(foreign);
        verify(files, never()).delete(ID);
        verify(states, never()).transition(anyString(), any(), any());
    }

    @Test
    void aReceivingArchiveThatCannotBeTrimmedFailsTheImport() {
        ImportJob receiving = receivingJob();
        when(states.current()).thenReturn(Optional.of(receiving));
        when(files.archives()).thenReturn(List.of());
        when(files.pathOf(anyString())).thenAnswer(invocation -> Path.of(invocation.getArgument(0, String.class) + ".zip"));
        when(files.exists(ID)).thenReturn(true);
        when(files.size(ID)).thenReturn(20L);
        doThrow(new UncheckedIOException(new IOException("read-only"))).when(files).truncate(ID, 10);

        recovery.recover();

        verify(states).transition(eq(ID), eq(ImportStatus.RECEIVING), any());
    }

    @Test
    void aDownloadThatCannotBeDeletedStillAsksForTheLinkAgain() {
        ImportJob downloading = receivingJob().withStatus(ImportStatus.DOWNLOADING);
        when(states.current()).thenReturn(Optional.of(downloading));
        when(files.archives()).thenReturn(List.of());
        when(files.pathOf(anyString())).thenAnswer(invocation -> Path.of(invocation.getArgument(0, String.class) + ".zip"));
        doThrow(new UncheckedIOException(new IOException("busy"))).when(files).delete(ID);

        recovery.recover();

        InOrder order = inOrder(states, files);
        order.verify(states).transition(eq(ID), eq(ImportStatus.DOWNLOADING), any());
        order.verify(files).delete(ID);
    }

    @Test
    void aFinishedImportWhoseArchiveCannotBeDeletedDoesNotStopTheRecovery() {
        ImportJob completed = receivingJob().withStatus(ImportStatus.COMPLETED);
        when(states.current()).thenReturn(Optional.of(completed));
        when(files.archives()).thenReturn(List.of());
        when(files.pathOf(anyString())).thenAnswer(invocation -> Path.of(invocation.getArgument(0, String.class) + ".zip"));
        doThrow(new UncheckedIOException(new IOException("busy"))).when(files).delete(ID);

        recovery.recover();

        verify(files).delete(ID);
        verify(states, never()).transition(anyString(), any(), any());
    }

    @Test
    void recoveryRunsAsADatabaseJob() {
        when(states.current()).thenReturn(Optional.empty());

        recovery.recover();

        verify(databaseJobs).run(eq("Recovering the modl.gg import"), any());
    }

    private static ImportJob receivingJob() {
        return ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, NOW).withReceivedBytes(10);
    }

    private static ImportJob reviewJob() {
        Instant updated = NOW.minus(ImportRecovery.UNCONFIRMED_LIFETIME).minus(Duration.ofHours(1));
        return ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, updated)
            .withReceivedBytes(10)
            .withStatus(ImportStatus.REVIEW);
    }
}
