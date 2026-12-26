package gg.modl.backend.infrastructure.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.sql.DatabaseWorkExecutor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ScheduledDatabaseJobsTest {
    @Test
    void nothingRunsBeforeThisStartHasCommitted() {
        AtomicBoolean committed = new AtomicBoolean();
        AtomicInteger runs = new AtomicInteger();
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, DatabaseWorkExecutor.JOB_THREADS)) {
            ScheduledDatabaseJobs jobs = new ScheduledDatabaseJobs(work, committed::get, BulkWorkPause.NEVER);

            assertThat(jobs.run("A test job", runs::incrementAndGet)).isFalse();
            assertThat(runs).hasValue(0);

            committed.set(true);
            assertThat(jobs.run("A test job", runs::incrementAndGet)).isTrue();
            assertThat(runs).hasValue(1);
        }
    }

    @Test
    void aFailedJobReportsThatItDidNotComplete() {
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, DatabaseWorkExecutor.JOB_THREADS)) {
            ScheduledDatabaseJobs jobs = new ScheduledDatabaseJobs(work, () -> true, BulkWorkPause.NEVER);

            assertThat(jobs.run("A failing job", () -> {
                throw new IllegalStateException("failed");
            })).isFalse();
        }
    }

    @Test
    void bulkWorkWaitsWhileItIsPausedButOtherJobsRun() {
        AtomicBoolean paused = new AtomicBoolean(true);
        AtomicInteger runs = new AtomicInteger();
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, DatabaseWorkExecutor.JOB_THREADS)) {
            ScheduledDatabaseJobs jobs = new ScheduledDatabaseJobs(work, () -> true, paused::get);

            assertThat(jobs.runBulk("A bulk job", runs::incrementAndGet)).isFalse();
            assertThat(runs).hasValue(0);
            assertThat(jobs.run("A small job", runs::incrementAndGet)).isTrue();
            assertThat(runs).hasValue(1);

            paused.set(false);
            assertThat(jobs.runBulk("A bulk job", runs::incrementAndGet)).isTrue();
            assertThat(runs).hasValue(2);
        }
    }

    @Test
    void bulkJobsLeaveTheThreadsOfTheOtherJobsFree() {
        AtomicReference<String> bulkThread = new AtomicReference<>();
        AtomicReference<String> jobThread = new AtomicReference<>();
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, DatabaseWorkExecutor.JOB_THREADS)) {
            ScheduledDatabaseJobs jobs = new ScheduledDatabaseJobs(work, () -> true, BulkWorkPause.NEVER);

            jobs.runBulk("A bulk job", () -> bulkThread.set(Thread.currentThread().getName()));
            jobs.run("A small job", () -> jobThread.set(Thread.currentThread().getName()));
        }
        assertThat(bulkThread.get()).startsWith("modl-db-bulk-");
        assertThat(jobThread.get()).startsWith("modl-db-job-");
    }
}
