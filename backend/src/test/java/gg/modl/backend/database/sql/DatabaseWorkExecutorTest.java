package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class DatabaseWorkExecutorTest {
    private static final long WAIT_SECONDS = 10;

    @Test
    void aJobThatStartsAJobCompletesOnTheOnlyThread() throws Exception {
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, 1)) {
            List<String> steps = new CopyOnWriteArrayList<>();

            CompletableFuture.runAsync(() -> work.runJob(() -> {
                steps.add("outer starts");
                work.runJob(() -> steps.add("inner"));
                steps.add("outer ends");
            })).get(WAIT_SECONDS, TimeUnit.SECONDS);

            assertThat(steps).containsExactly("outer starts", "inner", "outer ends");
        }
    }

    @Test
    void jobsThatStartJobsTogetherOnEveryThreadAllComplete() throws Exception {
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, DatabaseWorkExecutor.JOB_THREADS)) {
            CountDownLatch everyThreadHeld = new CountDownLatch(DatabaseWorkExecutor.JOB_THREADS);
            List<String> inner = new CopyOnWriteArrayList<>();
            Runnable nesting = () -> work.runJob(() -> {
                everyThreadHeld.countDown();
                awaitHeld(everyThreadHeld);
                work.runJob(() -> inner.add("inner"));
            });
            CompletableFuture<?>[] callers = new CompletableFuture<?>[DatabaseWorkExecutor.JOB_THREADS];
            for (int index = 0; index < callers.length; index++) {
                CompletableFuture<Void> caller = new CompletableFuture<>();
                Thread.ofPlatform().daemon().start(() -> {
                    nesting.run();
                    caller.complete(null);
                });
                callers[index] = caller;
            }

            CompletableFuture.allOf(callers).get(WAIT_SECONDS, TimeUnit.SECONDS);

            assertThat(inner).hasSize(DatabaseWorkExecutor.JOB_THREADS);
        }
    }

    @Test
    void theFailureOfANestedJobReachesTheJobThatStartedIt() {
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, 1)) {
            IllegalArgumentException failure = new IllegalArgumentException("nested");

            assertThatThrownBy(() -> work.runJob(() -> work.runJob(() -> {
                throw failure;
            }))).isSameAs(failure);
        }
    }

    @Test
    void aJobMayWaitForAReportButAReportCanStartNoOtherWork() {
        try (DatabaseWorkExecutor work = new DatabaseWorkExecutor(1, 1)) {
            List<Integer> reports = new CopyOnWriteArrayList<>();

            work.runJob(() -> reports.add(work.run(() -> 7)));

            assertThat(reports).containsExactly(7);
            assertThatThrownBy(() -> work.run(() -> {
                work.runJob(() -> reports.add(8));
                return null;
            })).isInstanceOf(IllegalStateException.class).hasMessageContaining("report");
            assertThatThrownBy(() -> work.run(() -> work.run(() -> 9))).isInstanceOf(IllegalStateException.class);
            assertThat(reports).containsExactly(7);
        }
    }

    @Test
    void aJobOfOneExecutorRunsOnTheThreadsOfAnother() {
        try (DatabaseWorkExecutor first = new DatabaseWorkExecutor(1, 1);
             DatabaseWorkExecutor second = new DatabaseWorkExecutor(1, 1)) {
            List<Thread> threads = new CopyOnWriteArrayList<>();

            first.runJob(() -> {
                threads.add(Thread.currentThread());
                second.runJob(() -> threads.add(Thread.currentThread()));
            });

            assertThat(threads).hasSize(2).doesNotHaveDuplicates();
        }
    }

    private static void awaitHeld(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
