package gg.modl.minecraft.replay.recording;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SerialExecutorTest {
    @Test
    void aFailingTaskDoesNotStopTheTasksAfterIt() {
        List<String> ran = new ArrayList<>();
        List<RuntimeException> failures = new ArrayList<>();
        SerialExecutor executor = new SerialExecutor(Runnable::run, failures::add);
        executor.execute(() -> ran.add("first"));
        executor.execute(() -> {
            throw new IllegalStateException("boom");
        });
        executor.execute(() -> ran.add("third"));
        assertEquals(List.of("first", "third"), ran);
        assertEquals(1, failures.size());
    }

    @Test
    void tasksNeverOverlapAndKeepTheirOrderOnSeveralThreads() throws InterruptedException {
        int tasks = 500;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            SerialExecutor executor = new SerialExecutor(pool, e -> { });
            List<Integer> ran = Collections.synchronizedList(new ArrayList<>());
            AtomicInteger running = new AtomicInteger();
            AtomicBoolean overlapped = new AtomicBoolean();
            CountDownLatch done = new CountDownLatch(tasks);
            for (int i = 0; i < tasks; i++) {
                int task = i;
                executor.execute(() -> {
                    if (running.incrementAndGet() > 1) overlapped.set(true);
                    ran.add(task);
                    LockSupport.parkNanos(1);
                    running.decrementAndGet();
                    done.countDown();
                });
            }

            assertTrue(done.await(10, TimeUnit.SECONDS));
            assertFalse(overlapped.get());
            assertEquals(IntStream.range(0, tasks).boxed().toList(), ran);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aPoolThatRefusesLeavesNoTaskBehind() {
        List<String> ran = new ArrayList<>();
        SerialExecutor executor = new SerialExecutor(task -> {
            throw new RejectedExecutionException("stopped");
        }, e -> { });

        executor.execute(() -> {
            ran.add("first");
            executor.execute(() -> ran.add("second"));
        });
        executor.execute(() -> ran.add("third"));

        assertEquals(List.of("first", "second", "third"), ran);
    }

    @Test
    void anErrorInATaskLetsTheFollowingTasksRun() {
        List<String> ran = new ArrayList<>();
        List<Error> errors = new ArrayList<>();
        Executor pool = task -> {
            try {
                task.run();
            } catch (AssertionError e) {
                errors.add(e);
            }
        };
        SerialExecutor executor = new SerialExecutor(pool, e -> { });

        executor.execute(() -> {
            executor.execute(() -> ran.add("second"));
            throw new AssertionError("broken");
        });
        executor.execute(() -> ran.add("third"));

        assertEquals(1, errors.size());
        assertEquals(List.of("second", "third"), ran);
    }
}
