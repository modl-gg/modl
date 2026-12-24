package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class ImmediateScheduler implements FeatureScheduler {
    @Override
    public void runOnMainThread(Runnable task) {
        task.run();
    }

    @Override
    public void runForPlayer(UUID player, Runnable task) {
        task.run();
    }

    @Override
    public void runForPlayer(UUID playerUuid, Runnable task, Runnable gone) {
        task.run();
    }

    @Override
    public void runLater(Runnable task, long delayTicks) {
        task.run();
    }

    @Override
    public void runAsync(Runnable task) {
        task.run();
    }

    @Override
    public void runForPlayerLater(UUID playerUuid, Runnable task, long delayTicks) {
        task.run();
    }

    @Override
    public FeatureTask runTimerAsync(Runnable task, long delay, long period, TimeUnit unit) {
        return () -> {
        };
    }

    @Override
    public void cancelTask(FeatureTask task) {
    }
}
