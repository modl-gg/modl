package gg.modl.backend.infrastructure.scheduling;

import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.sql.DatabaseWorkExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ScheduledDatabaseJobs {
    private final DatabaseWorkExecutor work;
    private final InstanceReadiness readiness;
    private final BulkWorkPause bulkWorkPause;

    public boolean run(String description, Runnable job) {
        return runOnLane(description, () -> work.runJob(job));
    }

    public boolean runBulk(String description, Runnable job) {
        if (bulkWorkPause.pausesBulkWork()) {
            log.debug("{} skipped while an update or a database move is running", description);
            return false;
        }
        return runOnLane(description, () -> work.runBulkJob(job));
    }

    private boolean runOnLane(String description, Runnable submission) {
        if (!readiness.committed()) {
            log.debug("{} skipped until this start has committed", description);
            return false;
        }
        try {
            submission.run();
            return true;
        } catch (DatabaseUnavailableException e) {
            log.debug("{} skipped while the database is unavailable", description);
        } catch (RuntimeException e) {
            log.warn("{} failed", description, e);
        }
        return false;
    }
}
