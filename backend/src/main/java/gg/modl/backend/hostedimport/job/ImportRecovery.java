package gg.modl.backend.hostedimport.job;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.repository.HostedImportStateRepository;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImportRecovery {
    static final Duration UNCONFIRMED_LIFETIME = Duration.ofDays(2);
    private static final Set<ImportStatus> UNCONFIRMED = EnumSet.of(ImportStatus.RECEIVING, ImportStatus.REVIEW, ImportStatus.FAILED);
    private static final Set<ImportStatus> WITHOUT_ARCHIVE = EnumSet.of(ImportStatus.NONE, ImportStatus.COMPLETED, ImportStatus.ABANDONED,
        ImportStatus.FAILED);

    private final ImportStates states;
    private final HostedImportStateRepository stateRepository;
    private final ImportArchiveFiles files;
    private final ImportWorker worker;
    private final ImportVerifier verifier;
    private final ImportApplier applier;
    private final ArchiveSession session;
    private final ScheduledDatabaseJobs databaseJobs;
    private final UnitOfWork unitOfWork;
    private final ImportOutcomes outcomes;
    private final Environment environment;
    private final Clock clock;

    @EventListener(InstanceCommittedEvent.class)
    public void recover() {
        databaseJobs.run("Recovering the modl.gg import", () -> {
            states.current().ifPresent(this::recover);
            deleteLeftoverArchives();
        });
    }

    private void recover(ImportJob job) {
        Instant now = clock.instant();
        switch (job.status()) {
            case RECEIVING -> {
                if (!files.exists(job.id()) || !trimToReceived(job)) {
                    states.transition(job.id(), ImportStatus.RECEIVING, current -> current.failed(ImportReason.ARCHIVE_MISSING, now));
                }
            }
            case DOWNLOADING ->
                states.transition(job.id(), ImportStatus.DOWNLOADING, current -> current.failed(ImportReason.LINK_REENTRY_REQUIRED, now));
            case VERIFYING, REVIEW -> {
                states.transition(job.id(), job.status(), current -> current.withStatus(ImportStatus.VERIFYING).withUpdatedAt(now));
                worker.submit(() -> verifier.verify(job.id()));
            }
            case APPLYING -> {
                if (environment.getProperty(LauncherProtocol.RAN_OUT_OF_MEMORY, Boolean.class, false)) {
                    log.error("modl ran out of memory while the import from modl.gg ran. Give modl more memory with -Xmx before you resume it.");
                    worker.submit(() -> outcomes.paused(job.id(), new ImportFailure(ImportReason.UNEXPECTED), worker.stopSignal(job.id())));
                } else {
                    worker.submit(() -> applier.apply(job.id(), true));
                }
            }
            case PAUSED -> {
                if (!files.exists(job.id())) {
                    states.transition(job.id(), ImportStatus.PAUSED, current -> current.paused(ImportReason.ARCHIVE_MISSING, now));
                }
            }
            case NONE, COMPLETED, ABANDONED, FAILED -> { }
        }
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT15M")
    public void expireUnconfirmed() {
        databaseJobs.run("Removing unconfirmed import archives", () -> {
            Instant cutoff = clock.instant().minus(UNCONFIRMED_LIFETIME);
            states.current()
                .filter(job -> UNCONFIRMED.contains(job.status()) && job.updatedAt().isBefore(cutoff))
                .ifPresent(this::expire);
            deleteLeftoverArchives();
        });
    }

    private void expire(ImportJob job) {
        unitOfWork.write(() -> {
            stateRepository.find()
                .filter(stored -> stored.job().id().equals(job.id()) && stored.job().status() == job.status())
                .ifPresent(stored -> {
                    stateRepository.deleteAll();
                    unitOfWork.afterCommit(() -> {
                        worker.cancel(job.id());
                        session.forget();
                        log.info("Removed an unconfirmed import from modl.gg after {} hours", UNCONFIRMED_LIFETIME.toHours());
                        files.delete(job.id());
                    });
                });
        });
    }

    private boolean trimToReceived(ImportJob job) {
        try {
            if (files.size(job.id()) > job.receivedBytes()) {
                files.truncate(job.id(), job.receivedBytes());
            }
            return true;
        } catch (ImportFailure | UncheckedIOException e) {
            log.warn("The received part of the modl.gg import {} could not be read", files.pathOf(job.id()), e);
            return false;
        }
    }

    private void deleteLeftoverArchives() {
        List<String> stored = files.archives();
        Optional<String> inUse = states.current().filter(job -> !WITHOUT_ARCHIVE.contains(job.status())).map(ImportJob::id);
        stored.stream().filter(importId -> inUse.filter(importId::equals).isEmpty()).forEach(files::delete);
    }
}
