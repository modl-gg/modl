package gg.modl.minecraft.features;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

public final class FakeFeatureScheduler implements FeatureScheduler {
    private final boolean queued;
    private final Deque<Runnable> mainThreadTasks = new ArrayDeque<>();
    private final Deque<Runnable> asyncTasks = new ArrayDeque<>();
    private final List<Timer> timers = new ArrayList<>();

    private Predicate<UUID> online = player -> true;
    private BiConsumer<UUID, Runnable> aroundPlayerTask = (player, task) -> task.run();

    private FakeFeatureScheduler(boolean queued) {
        this.queued = queued;
    }

    public static FakeFeatureScheduler inline() {
        return new FakeFeatureScheduler(false);
    }

    public static FakeFeatureScheduler queued() {
        return new FakeFeatureScheduler(true);
    }

    public FakeFeatureScheduler onlineWhen(Predicate<UUID> online) {
        this.online = online;
        return this;
    }

    public FakeFeatureScheduler aroundPlayerTasks(BiConsumer<UUID, Runnable> aroundPlayerTask) {
        this.aroundPlayerTask = aroundPlayerTask;
        return this;
    }

    public int mainThreadTasks() {
        return mainThreadTasks.size();
    }

    public int asyncTasks() {
        return asyncTasks.size();
    }

    public void runMainThreadTasks() {
        drain(mainThreadTasks);
    }

    public void runAsyncTasks() {
        drain(asyncTasks);
    }

    public int timers() {
        return timers.size();
    }

    public void runTimers() {
        for (Timer timer : new ArrayList<>(timers)) {
            if (timers.contains(timer)) timer.task.run();
        }
    }

    @Override
    public void runOnMainThread(Runnable task) {
        runOrQueue(mainThreadTasks, task);
    }

    @Override
    public void runForPlayer(UUID playerUuid, Runnable task) {
        runForPlayer(playerUuid, task, () -> { });
    }

    @Override
    public void runForPlayer(UUID playerUuid, Runnable task, Runnable gone) {
        runOrQueue(mainThreadTasks, () -> {
            if (online.test(playerUuid)) aroundPlayerTask.accept(playerUuid, task);
            else gone.run();
        });
    }

    @Override
    public void runLater(Runnable task, long delayTicks) {
        runOrQueue(mainThreadTasks, task);
    }

    @Override
    public void runAsync(Runnable task) {
        runOrQueue(asyncTasks, task);
    }

    @Override
    public void runForPlayerLater(UUID playerUuid, Runnable task, long delayTicks) {
        runForPlayer(playerUuid, task);
    }

    @Override
    public FeatureTask runTimerAsync(Runnable task, long delay, long period, TimeUnit unit) {
        Timer timer = new Timer(task);
        timers.add(timer);
        return timer;
    }

    @Override
    public void cancelTask(FeatureTask task) {
        task.cancel();
    }

    private void runOrQueue(Deque<Runnable> tasks, Runnable task) {
        if (queued) tasks.add(task);
        else task.run();
    }

    private static void drain(Deque<Runnable> tasks) {
        Runnable next;
        while ((next = tasks.poll()) != null) next.run();
    }

    private final class Timer implements FeatureTask {
        private final Runnable task;

        private Timer(Runnable task) {
            this.task = task;
        }

        @Override
        public void cancel() {
            timers.remove(this);
        }
    }
}
