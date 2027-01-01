package gg.modl.backend.hostedimport.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository.StoredJob;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.update.deployment.LauncherProtocol;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.env.MockEnvironment;

class ImportRecoveryTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final String FOREIGN = "bbbbbbbb-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final Instant NOW = Instant.parse("2026-11-23T00:00:00Z");

    private final ImportStates states = mock(ImportStates.class);
    private final HostedImportStateRepository stateRepository = mock(HostedImportStateRepository.class);
    private final ImportArchiveFiles files = mock(ImportArchiveFiles.class);
    private final ImportWorker worker = mock(ImportWorker.class);
    private final ArchiveSession session = mock(ArchiveSession.class);
    private final ScheduledDatabaseJobs databaseJobs = mock(ScheduledDatabaseJobs.class);
    private final ImportOutcomes outcomes = mock(ImportOutcomes.class);
    private final ImportApplier applier = mock(ImportApplier.class);
    private final MockEnvironment environment = new MockEnvironment();
    private final ImportRecovery recovery = new ImportRecovery(states, stateRepository, files, worker,
        mock(ImportVerifier.class), applier, session, databaseJobs, new ImmediateUnitOfWork(), outcomes, environment,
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
    void anImportThatRanWhenModlRanOutOfMemoryIsPausedInsteadOfResumed() {
        when(states.current()).thenReturn(Optional.of(reviewJob().withStatus(ImportStatus.APPLYING)));
        environment.setProperty(LauncherProtocol.RAN_OUT_OF_MEMORY, "true");

        recovery.recover();

        verify(outcomes, never()).paused(any(), any(), any());
        ArgumentCaptor<Runnable> submitted = ArgumentCaptor.forClass(Runnable.class);
        verify(worker).submit(submitted.capture());
        submitted.getValue().run();
        verify(outcomes).paused(eq(ID), any(ImportFailure.class), any());
        verifyNoInteractions(applier);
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
    void onlyTheArchiveOfTheCurrentImportIsKept() {
        when(states.current()).thenReturn(Optional.of(receivingJob()));
        when(files.archives()).thenReturn(List.of(FOREIGN, ID));
        when(files.exists(ID)).thenReturn(true);
        when(files.size(ID)).thenReturn(10L);

        recovery.recover();

        verify(files).delete(FOREIGN);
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
    void anInterruptedDownloadAsksForTheLinkAgainBeforeItsFileIsDeleted() {
        ImportJob downloading = receivingJob().withStatus(ImportStatus.DOWNLOADING);
        when(states.current()).thenReturn(Optional.of(downloading))
            .thenReturn(Optional.of(downloading.withStatus(ImportStatus.FAILED)));
        when(files.archives()).thenReturn(List.of(ID));

        recovery.recover();

        InOrder order = inOrder(states, files);
        order.verify(states).transition(eq(ID), eq(ImportStatus.DOWNLOADING), any());
        order.verify(files).delete(ID);
    }

    @Test
    void theHourlyJobDeletesTheArchivesOfFinishedImports() {
        for (ImportStatus finished : List.of(ImportStatus.COMPLETED, ImportStatus.ABANDONED, ImportStatus.FAILED)) {
            clearInvocations(files);
            when(states.current()).thenReturn(Optional.of(receivingJob().withStatus(finished)));
            when(files.archives()).thenReturn(List.of(ID, FOREIGN));

            recovery.expireUnconfirmed();

            verify(files).delete(ID);
            verify(files).delete(FOREIGN);
        }
    }

    @Test
    void anArchiveCreatedAfterTheListingIsNeverDeleted() {
        when(states.current()).thenReturn(Optional.empty());
        when(files.archives()).thenAnswer(listing -> {
            when(states.current()).thenReturn(Optional.of(receivingJob()));
            return List.of(ID);
        });

        recovery.expireUnconfirmed();

        verify(files, never()).delete(anyString());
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
