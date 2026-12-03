package gg.modl.backend.hostedimport.job;

import gg.modl.backend.database.ConstraintViolations;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.intake.RetryPause;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImportOutcomes {
    static final Duration RETRY_DELAY = Duration.ofSeconds(15);
    static final Duration TRANSIENT_LIMIT = Duration.ofHours(1);

    private final ImportStates states;
    private final ConstraintViolations violations;
    private final ImportArchiveFiles files;
    private final ArchiveSession session;
    private final ImportNotices notices;
    private final RetryPause retryPause;
    private final Clock clock;

    public void retryWhileTransient(String importId, ImportStatus during, BooleanSupplier stopRequested, Runnable attempt) {
        ImportReason waitingFor = null;
        Instant givesUpAt = null;
        while (!stopRequested.getAsBoolean()) {
            try {
                attempt.run();
                return;
            } catch (RuntimeException failure) {
                ImportReason reason = classify(failure);
                if (failure instanceof ImportFailure || !isTransient(reason)) {
                    failed(importId, during, failure, stopRequested);
                    return;
                }
                Instant now = clock.instant();
                if (givesUpAt == null) {
                    givesUpAt = now.plus(TRANSIENT_LIMIT);
                    announceWaiting(reason);
                } else if (!now.isBefore(givesUpAt)) {
                    failed(importId, during, new ImportFailure(reason), stopRequested);
                    return;
                }
                if (reason != waitingFor) {
                    waitingFor = reason;
                    recordWaiting(importId, during, reason, now);
                }
                if (!waitBeforeRetry(stopRequested)) {
                    return;
                }
            }
        }
    }

    private void announceWaiting(ImportReason reason) {
        log.warn("The import from modl.gg met {} and retries every {} seconds for up to {} minutes", reason,
            RETRY_DELAY.toSeconds(), TRANSIENT_LIMIT.toMinutes());
        notices.waiting(reason, TRANSIENT_LIMIT);
    }

    private void recordWaiting(String importId, ImportStatus during, ImportReason reason, Instant now) {
        try {
            states.transition(importId, during, job -> job.withReason(reason).withUpdatedAt(now));
        } catch (RuntimeException failure) {
            log.debug("The import from modl.gg could not record that it is waiting", failure);
        }
    }

    private static boolean isTransient(ImportReason reason) {
        return reason == ImportReason.DATABASE_UNAVAILABLE || reason == ImportReason.DISK_SPACE;
    }

    public void failed(String importId, ImportStatus during, Throwable failure, BooleanSupplier stopRequested) {
        if (stopRequested.getAsBoolean()) {
            return;
        }
        ImportReason reason = failure instanceof ImportFailure known ? known.reason() : classify(failure);
        if (reason == ImportReason.UNEXPECTED) {
            logWithoutContent(failure);
        }
        recordUntilStored(stopRequested, () -> {
            if (states.transition(importId, during, job -> job.failed(reason, clock.instant())).isPresent()) {
                session.forget();
                files.delete(importId);
            }
        });
    }

    public void paused(String importId, Throwable failure, BooleanSupplier stopRequested) {
        if (stopRequested.getAsBoolean()) {
            return;
        }
        ImportReason reason = pauseReason(failure);
        if (reason == ImportReason.UNEXPECTED) {
            logWithoutContent(failure);
        }
        if (reason == ImportReason.ARCHIVE_MISSING) {
            session.forget();
        }
        recordUntilStored(stopRequested, () -> {
            if (states.transition(importId, ImportStatus.APPLYING, job -> job.paused(reason, clock.instant())).isPresent()) {
                notices.paused(reason);
            }
        });
    }

    ImportReason pauseReason(Throwable failure) {
        if (failure instanceof ImportFailure known) {
            if (known.reason().pausesTheImport()) {
                return known.reason();
            }
            return known.reason().name().startsWith("ARCHIVE_") ? ImportReason.ARCHIVE_MISSING : ImportReason.UNEXPECTED;
        }
        return classify(failure);
    }

    private ImportReason classify(Throwable failure) {
        if (failure instanceof RuntimeException runtime) {
            if (violations.isDiskFull(runtime)) {
                return ImportReason.DISK_SPACE;
            }
            if (violations.isUnavailable(runtime)) {
                return ImportReason.DATABASE_UNAVAILABLE;
            }
        }
        return ImportReason.UNEXPECTED;
    }

    private void recordUntilStored(BooleanSupplier stopRequested, Runnable record) {
        while (!stopRequested.getAsBoolean()) {
            try {
                record.run();
                return;
            } catch (RuntimeException failure) {
                logWithoutContent(failure);
                if (!waitBeforeRetry(stopRequested)) {
                    return;
                }
            }
        }
    }

    private boolean waitBeforeRetry(BooleanSupplier stopRequested) {
        try {
            retryPause.pause(RETRY_DELAY, stopRequested);
            return !stopRequested.getAsBoolean();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void logWithoutContent(Throwable failure) {
        RuntimeException trace = new RuntimeException(causes(failure));
        trace.setStackTrace(failure.getStackTrace());
        log.error("The import from modl.gg met an unexpected error", trace);
    }

    private static String causes(Throwable failure) {
        StringBuilder names = new StringBuilder(failure.getClass().getName());
        Throwable cause = failure.getCause();
        for (int depth = 0; cause != null && depth < 8; depth++) {
            names.append(" caused by ").append(cause.getClass().getName());
            cause = cause.getCause();
        }
        return names.toString();
    }
}
