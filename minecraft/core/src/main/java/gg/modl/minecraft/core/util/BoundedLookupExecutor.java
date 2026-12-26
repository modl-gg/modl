package gg.modl.minecraft.core.util;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public final class BoundedLookupExecutor {
    private static final long SHUTDOWN_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final long IDLE_MILLIS = TimeUnit.SECONDS.toMillis(60);

    private final ThreadPoolExecutor pool;

    public BoundedLookupExecutor(String threadNamePrefix, int threads, int queueCapacity) {
        this(threadNamePrefix, threads, queueCapacity, IDLE_MILLIS);
    }

    BoundedLookupExecutor(String threadNamePrefix, int threads, int queueCapacity, long idleMillis) {
        this.pool = newDaemonPool(threadNamePrefix, threads, queueCapacity, idleMillis);
    }

    public <T> CompletableFuture<T> supplyAsync(Supplier<T> supplier) {
        try {
            return CompletableFuture.supplyAsync(supplier, pool);
        } catch (RejectedExecutionException refused) {
            return Java8Collections.failedFuture(refused);
        }
    }

    public void stopAccepting() {
        stopAccepting(pool);
    }

    public void awaitStopped(long deadlineNanos) {
        awaitStopped(pool, deadlineNanos);
    }

    public void shutdown() {
        stopAccepting();
        awaitStopped(System.nanoTime() + SHUTDOWN_TIMEOUT_NANOS);
    }

    public static ThreadPoolExecutor newDaemonPool(String threadNamePrefix, int threads, int queueCapacity) {
        return newDaemonPool(threadNamePrefix, threads, queueCapacity, IDLE_MILLIS);
    }

    public static void stopAccepting(ThreadPoolExecutor executor) {
        executor.shutdown();
    }

    public static void awaitStopped(ThreadPoolExecutor executor, long deadlineNanos) {
        try {
            if (!executor.awaitTermination(deadlineNanos - System.nanoTime(), TimeUnit.NANOSECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static ThreadPoolExecutor newDaemonPool(String threadNamePrefix, int threads, int queueCapacity,
                                                    long idleMillis) {
        AtomicInteger threadCounter = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(threads, threads, idleMillis, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                runnable -> {
                    Thread thread = new Thread(runnable, threadNamePrefix + "-" + threadCounter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
}
