package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.minecraft.modded.adapter.ModdedServer;

import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

final class ModdedFeatureScheduler implements FeatureScheduler {
    private final ModdedServer server;
    private final PluginLogger logger;
    private final ScheduledExecutorService async = Executors.newScheduledThreadPool(2, task -> {
        Thread thread = new Thread(task, "modl-features");
        thread.setDaemon(true);
        return thread;
    });

    ModdedFeatureScheduler(ModdedServer server, PluginLogger logger) {
        this.server = server;
        this.logger = logger;
    }

    @Override
    public void runOnMainThread(Runnable task) {
        server.execute(task);
    }

    @Override
    public void runForPlayer(UUID playerUuid, Runnable task) {
        server.execute(() -> {
            if (server.player(playerUuid) != null) task.run();
        });
    }

    @Override
    public void runForPlayer(UUID playerUuid, Runnable task, Runnable gone) {
        server.execute(() -> {
            if (server.player(playerUuid) != null) task.run();
            else gone.run();
        });
    }

    @Override
    public void runLater(Runnable task, long delayTicks) {
        server.execute(() -> server.later(task, delayTicks));
    }

    @Override
    public void runAsync(Runnable task) {
        async.execute(guarded(task));
    }

    @Override
    public void runForPlayerLater(UUID playerUuid, Runnable task, long delayTicks) {
        runLater(() -> {
            if (server.player(playerUuid) != null) task.run();
        }, delayTicks);
    }

    @Override
    public FeatureTask runTimerAsync(Runnable task, long delay, long period, TimeUnit unit) {
        ScheduledFuture<?> scheduled = async.scheduleAtFixedRate(guarded(task), delay, period, unit);
        return () -> scheduled.cancel(false);
    }

    @Override
    public void cancelTask(FeatureTask task) {
        task.cancel();
    }

    void shutdown() {
        async.shutdownNow();
    }

    private Runnable guarded(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException failure) {
                logger.warning("A modl server feature task failed", failure);
            }
        };
    }
}
