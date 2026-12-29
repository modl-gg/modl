package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ModdedFeatureSchedulerTest {
    private static final PluginLogger LOGGER =
            PluginLogger.fromJul(Logger.getLogger(ModdedFeatureSchedulerTest.class.getName()));

    private final ModdedFeatureScheduler scheduler = new ModdedFeatureScheduler(new ModdedServer(LOGGER), LOGGER);

    @AfterEach
    void stop() {
        scheduler.shutdown();
    }

    @Test
    void aTimerRunsOnAfterAnError() throws InterruptedException {
        CountDownLatch runs = new CountDownLatch(3);

        scheduler.runTimerAsync(() -> {
            runs.countDown();
            throw new NoSuchMethodError("missing on this server");
        }, 0, 1, TimeUnit.MILLISECONDS);

        assertTrue(runs.await(10, TimeUnit.SECONDS));
    }
}
