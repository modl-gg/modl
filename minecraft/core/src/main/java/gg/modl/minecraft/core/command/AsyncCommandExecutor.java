package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.util.PluginLogger;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class AsyncCommandExecutor {
    static final int MAX_THREADS = 4;
    static final int QUEUE_CAPACITY = 64;

    private final ThreadPoolExecutor executor;
    private final Set<String> asyncCommandAliases;
    private final PluginLogger logger;

    public AsyncCommandExecutor(PluginLogger logger) {
        this.logger = logger;
        this.executor = new ThreadPoolExecutor(
                MAX_THREADS, MAX_THREADS,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(QUEUE_CAPACITY),
                r -> {
                    Thread t = new Thread(r, "modl-AsyncCmd");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
        this.executor.allowCoreThreadTimeOut(true);
        this.asyncCommandAliases = ConcurrentHashMap.newKeySet();
    }

    public void registerAsyncAlias(String alias) {
        asyncCommandAliases.add(alias.toLowerCase(Locale.ROOT));
    }

    public boolean isAsyncCommand(String baseCommand) {
        return asyncCommandAliases.contains(baseCommand.toLowerCase(Locale.ROOT));
    }

    public void execute(Runnable task, Runnable onRejected) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException ex) {
            reportRejection();
            onRejected.run();
        }
    }

    private void reportRejection() {
        if (executor.isShutdown()) {
            logger.debug("Refused a command task because the async command executor is stopping.");
            return;
        }
        logger.warning("Refused a command task because all " + MAX_THREADS + " async command threads and "
                + QUEUE_CAPACITY + " queue slots are busy.");
    }

    public void executeOrReject(Runnable task) {
        executor.execute(task);
    }

    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
