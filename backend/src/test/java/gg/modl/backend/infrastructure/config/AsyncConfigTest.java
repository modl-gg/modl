package gg.modl.backend.infrastructure.config;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskRejectedException;

class AsyncConfigTest {

    @Test
    void closingTheApplicationExecutorWaitsForRunningTasksAndRefusesNewOnes() throws InterruptedException {
        SimpleAsyncTaskExecutor executor = new AsyncConfig().applicationTaskExecutor();
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean finished = new AtomicBoolean();
        executor.execute(() -> {
            started.countDown();
            try {
                Thread.sleep(200);
                finished.set(true);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));

        executor.close();

        assertTrue(finished.get());
        assertThrows(TaskRejectedException.class, () -> executor.execute(() -> finished.set(false)));
    }

    @Test
    void theApplicationExecutorRunsEachTaskOnAVirtualThread() throws InterruptedException {
        SimpleAsyncTaskExecutor executor = new AsyncConfig().applicationTaskExecutor();
        CountDownLatch ran = new CountDownLatch(1);
        AtomicBoolean virtual = new AtomicBoolean();
        try {
            executor.execute(() -> {
                virtual.set(Thread.currentThread().isVirtual());
                ran.countDown();
            });
            assertTrue(ran.await(5, TimeUnit.SECONDS));
        } finally {
            executor.close();
        }

        assertTrue(virtual.get());
    }
}
