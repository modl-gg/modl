package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsyncCommandExecutorTest {
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final AsyncCommandExecutor executor = new AsyncCommandExecutor(logger);
    private final CountDownLatch release = new CountDownLatch(1);

    @AfterEach
    void stop() {
        release.countDown();
        executor.shutdown();
    }

    @Test
    void aTaskTheSaturatedExecutorCannotTakeRunsItsRejection() {
        AtomicInteger rejections = new AtomicInteger();
        for (int i = 0; i < AsyncCommandExecutor.MAX_THREADS + AsyncCommandExecutor.QUEUE_CAPACITY; i++) {
            executor.execute(this::awaitRelease, rejections::incrementAndGet);
        }
        assertEquals(0, rejections.get());

        executor.execute(this::awaitRelease, rejections::incrementAndGet);

        assertEquals(1, rejections.get());
        assertEquals(1, logger.warnings().size());
        assertTrue(logger.warnings().get(0).contains("busy"));
    }

    @Test
    void aTaskAfterShutdownRunsItsRejectionWithoutAWarning() {
        executor.shutdown();
        AtomicInteger rejections = new AtomicInteger();

        executor.execute(() -> { }, rejections::incrementAndGet);

        assertEquals(1, rejections.get());
        assertTrue(logger.warnings().isEmpty());
        assertEquals(1, logger.debugs().size());
    }

    private void awaitRelease() {
        try {
            release.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
