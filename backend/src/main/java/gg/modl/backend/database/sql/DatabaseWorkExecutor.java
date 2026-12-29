package gg.modl.backend.database.sql;

import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.failure.DatabaseUnavailableException.Reason;
import gg.modl.backend.database.unit.InFlightUnits;
import gg.modl.backend.database.unit.ReportExecutor;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public final class DatabaseWorkExecutor implements ReportExecutor, InFlightUnits, AutoCloseable {
    public static final int JOB_THREADS = 2;
    private static final int BULK_THREADS = 1;

    private final Lane reports;
    private final Lane jobs;
    private final Lane bulk;

    public DatabaseWorkExecutor(int reportThreads, int jobThreads) {
        this.reports = new Lane(reportThreads, "modl-db-report-");
        this.jobs = new Lane(jobThreads, "modl-db-job-");
        this.bulk = new Lane(BULK_THREADS, "modl-db-bulk-");
    }

    @Override
    public <T> T run(Supplier<T> report) {
        return reports.call(report::get);
    }

    public void runJob(Runnable job) {
        runOn(jobs, job);
    }

    public void runBulkJob(Runnable job) {
        runOn(bulk, job);
    }

    private void runOn(Lane lane, Runnable job) {
        if (reports.runsCurrentThread()) {
            throw new IllegalStateException("A report cannot start a database job");
        }
        if (jobs.runsCurrentThread() || bulk.runsCurrentThread()) {
            job.run();
            return;
        }
        lane.call(() -> {
            job.run();
            return null;
        });
    }

    @Override
    public int inFlight() {
        return reports.inFlight() + jobs.inFlight() + bulk.inFlight();
    }

    public void stopAccepting() {
        reports.pool.shutdown();
        jobs.pool.shutdown();
        bulk.pool.shutdown();
    }

    @Override
    public void close() {
        reports.pool.shutdownNow();
        jobs.pool.shutdownNow();
        bulk.pool.shutdownNow();
    }

    private static <T> T await(Future<T> future) {
        try {
            return future.get();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(cause);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new DatabaseBusyException("Interrupted while waiting for database work", DatabaseBusyException.LANE_RETRY_AFTER, e);
        }
    }

    private static final class Lane {
        private final ThreadPoolExecutor pool;

        private Lane(int threads, String namePrefix) {
            AtomicInteger counter = new AtomicInteger();
            this.pool = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(),
                task -> new LaneThread(this, task, namePrefix + counter.incrementAndGet()));
        }

        private boolean runsCurrentThread() {
            return Thread.currentThread() instanceof LaneThread thread && thread.lane == this;
        }

        private int inFlight() {
            return pool.getActiveCount() + pool.getQueue().size();
        }

        private <T> T call(Callable<T> task) {
            if (runsCurrentThread()) {
                throw new IllegalStateException("Database work cannot wait for the lane it runs on");
            }
            return await(submit(task));
        }

        private <T> Future<T> submit(Callable<T> task) {
            try {
                return pool.submit(task);
            } catch (RejectedExecutionException e) {
                throw new DatabaseUnavailableException(Reason.SHUTTING_DOWN);
            }
        }
    }

    private static final class LaneThread extends Thread {
        private final Lane lane;

        private LaneThread(Lane lane, Runnable task, String name) {
            super(task, name);
            this.lane = lane;
            setDaemon(true);
        }
    }
}
