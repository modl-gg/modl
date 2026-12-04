package gg.modl.minecraft.spigot.features;

import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class SpigotFeatureSchedulerTest {

    @Test
    void shutdownStopsFoliaDelayExecutor() {
        RecordingScheduledExecutor executor = new RecordingScheduledExecutor();
        SpigotFeatureScheduler scheduler = new SpigotFeatureScheduler(mock(JavaPlugin.class), true, executor);

        scheduler.shutdown();

        assertTrue(executor.shutdownCalled);
    }

    @Test
    void timerDurationsBecomeTicksWithoutDroppingFractionsOfASecond() {
        assertEquals(20L, SpigotFeatureScheduler.ticks(1, TimeUnit.SECONDS));
        assertEquals(10L, SpigotFeatureScheduler.ticks(500, TimeUnit.MILLISECONDS));
        assertEquals(30L, SpigotFeatureScheduler.ticks(1500, TimeUnit.MILLISECONDS));
        assertEquals(1L, SpigotFeatureScheduler.ticks(0, TimeUnit.SECONDS));
    }

    private static class RecordingScheduledExecutor extends AbstractExecutorService implements ScheduledExecutorService {
        private boolean shutdownCalled;

        @Override
        public void shutdown() {
            shutdownCalled = true;
        }

        @Override
        public List<Runnable> shutdownNow() {
            shutdownCalled = true;
            return Collections.emptyList();
        }

        @Override
        public boolean isShutdown() {
            return shutdownCalled;
        }

        @Override
        public boolean isTerminated() {
            return shutdownCalled;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return shutdownCalled;
        }

        @Override
        public void execute(Runnable command) {
            command.run();
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
            return null;
        }

        @Override
        public <V> ScheduledFuture<V> schedule(Callable<V> callable, long delay, TimeUnit unit) {
            return null;
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(
                Runnable command, long initialDelay, long period, TimeUnit unit) {
            return null;
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(
                Runnable command, long initialDelay, long delay, TimeUnit unit) {
            return null;
        }
    }
}
