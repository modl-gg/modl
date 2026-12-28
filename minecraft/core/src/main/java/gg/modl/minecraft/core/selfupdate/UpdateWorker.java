package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class UpdateWorker {
    private static final String THREAD_NAME = "modl-self-update";
    private static final long STOP_WAIT_MILLIS = 3_000;

    private final PluginLogger logger;
    private final ScheduledThreadPoolExecutor thread = workerThread();
    private Runnable cancelRetry = UpdateWorker::nothingScheduled;

    UpdateWorker(PluginLogger logger) {
        this.logger = logger;
    }

    void run(Runnable task) {
        try {
            Scheduling.after(thread, task, 0, TimeUnit.MILLISECONDS, logger);
        } catch (RejectedExecutionException stoppingNow) {
            logger.debug("A modl update step was skipped because the server is stopping");
        }
    }

    void retryAfter(long minutes, Runnable task) {
        cancelRetry();
        try {
            cancelRetry = Scheduling.after(thread, task, minutes, TimeUnit.MINUTES, logger);
        } catch (RejectedExecutionException stoppingNow) {
            logger.debug("The modl update is not tried again because the server is stopping");
        }
    }

    void cancelRetry() {
        cancelRetry.run();
        cancelRetry = UpdateWorker::nothingScheduled;
    }

    void stop() {
        thread.shutdown();
        try {
            if (!thread.awaitTermination(STOP_WAIT_MILLIS, TimeUnit.MILLISECONDS)) {
                logger.debug("The modl update download is still stopping");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static ScheduledThreadPoolExecutor workerThread() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            thread.setContextClassLoader(UpdateWorker.class.getClassLoader());
            return thread;
        });
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    private static void nothingScheduled() {
    }
}
