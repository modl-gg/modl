package gg.modl.backend.hostedimport.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository.StoredJob;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.support.ImmediateUnitOfWork;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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

    private static ImportJob reviewJob() {
        Instant updated = NOW.minus(ImportRecovery.UNCONFIRMED_LIFETIME).minus(Duration.ofHours(1));
        return ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, updated)
            .withReceivedBytes(10)
            .withStatus(ImportStatus.REVIEW);
    }
}
