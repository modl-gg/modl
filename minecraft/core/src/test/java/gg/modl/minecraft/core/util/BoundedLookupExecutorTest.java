package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoundedLookupExecutorTest {
    private static final int THREADS = 4;
    private static final int QUEUE = 8;

    @Test
    void asManyLookupsRunAtOnceAsThereAreThreads() throws Exception {
        BoundedLookupExecutor lookups = new BoundedLookupExecutor("modl-test-lookup", THREADS, QUEUE);
        CountDownLatch running = new CountDownLatch(THREADS);
        CountDownLatch release = new CountDownLatch(1);
        try {
            List<CompletableFuture<Boolean>> answers = new ArrayList<>();
            for (int lookup = 0; lookup < THREADS; lookup++) {
                answers.add(lookups.supplyAsync(() -> {
                    running.countDown();
                    return awaited(release);
                }));
            }

            assertTrue(running.await(5, TimeUnit.SECONDS));
            release.countDown();
            for (CompletableFuture<Boolean> answer : answers) assertTrue(answer.get(5, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            lookups.shutdown();
        }
    }

    @Test
    void anIdlePoolKeepsNoThread() throws Exception {
        BoundedLookupExecutor lookups = new BoundedLookupExecutor("modl-test-lookup", THREADS, QUEUE, 20);
        try {
            Thread worker = lookups.supplyAsync(Thread::currentThread).get(5, TimeUnit.SECONDS);
            assertTrue(worker.isDaemon());
            assertTrue(worker.getName().startsWith("modl-test-lookup-"));

            worker.join(TimeUnit.SECONDS.toMillis(5));
            assertFalse(worker.isAlive());

            assertEquals("again", lookups.supplyAsync(() -> "again").get(5, TimeUnit.SECONDS));
        } finally {
            lookups.shutdown();
        }
    }

    @Test
    void aLookupAfterTheStopFails() {
        BoundedLookupExecutor lookups = new BoundedLookupExecutor("modl-test-lookup", THREADS, QUEUE);
        lookups.shutdown();

        ExecutionException refused = assertThrows(ExecutionException.class,
                () -> lookups.supplyAsync(() -> "late").get(5, TimeUnit.SECONDS));

        assertInstanceOf(RejectedExecutionException.class, refused.getCause());
    }

    @Test
    void aLookupQueuedBeforeTheStopStillRuns() throws Exception {
        BoundedLookupExecutor lookups = new BoundedLookupExecutor("modl-test-lookup", 1, QUEUE);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Boolean> running = lookups.supplyAsync(() -> awaited(release));
        CompletableFuture<String> queued = lookups.supplyAsync(() -> "queued");

        lookups.stopAccepting();
        release.countDown();
        lookups.awaitStopped(System.nanoTime() + TimeUnit.SECONDS.toNanos(5));

        assertTrue(running.get(5, TimeUnit.SECONDS));
        assertEquals("queued", queued.get(5, TimeUnit.SECONDS));
    }

    @Test
    void aLookupThatHangsPastTheDeadlineIsInterrupted() throws Exception {
        BoundedLookupExecutor lookups = new BoundedLookupExecutor("modl-test-lookup", THREADS, QUEUE);
        CountDownLatch running = new CountDownLatch(1);
        CompletableFuture<Boolean> hanging = lookups.supplyAsync(() -> {
            running.countDown();
            return awaited(new CountDownLatch(1));
        });
        assertTrue(running.await(5, TimeUnit.SECONDS));

        lookups.stopAccepting();
        lookups.awaitStopped(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(20));

        assertFalse(hanging.get(5, TimeUnit.SECONDS));
    }

    private static boolean awaited(CountDownLatch latch) {
        try {
            return latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            return false;
        }
    }
}
