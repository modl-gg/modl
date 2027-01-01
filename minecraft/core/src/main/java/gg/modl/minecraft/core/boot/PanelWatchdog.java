package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

final class PanelWatchdog {
    static final int MOST_RESTARTS = 3;
    static final long WINDOW_NANOS = TimeUnit.HOURS.toNanos(1);
    static final long PATIENCE_NANOS = TimeUnit.SECONDS.toNanos(60);
    private static final long CHECK_SECONDS = 10;
    private static final String THREAD = "modl-panel-watch";

    private final Panel panel;
    private final LongSupplier nanoClock;
    private final PluginLogger logger;
    private final Deque<Long> restarts = new ArrayDeque<>();
    private @Nullable Long silentSince;
    private boolean gaveUp;

    PanelWatchdog(Panel panel, LongSupplier nanoClock, PluginLogger logger) {
        this.panel = panel;
        this.nanoClock = nanoClock;
        this.logger = logger;
    }

    ScheduledExecutorService start() {
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, THREAD);
            thread.setDaemon(true);
            return thread;
        });
        Scheduling.withFixedDelay(timer, this::check, CHECK_SECONDS, CHECK_SECONDS, TimeUnit.SECONDS, logger);
        return timer;
    }

    void check() {
        if (!panel.shouldAnswer()) {
            silentSince = null;
            return;
        }
        if (panel.answers()) {
            silentSince = null;
            gaveUp = false;
            return;
        }
        long now = nanoClock.getAsLong();
        Long since = silentSince;
        if (since == null) {
            silentSince = now;
        } else if (now - since >= PATIENCE_NANOS) {
            bringBack(now);
        }
    }

    private void bringBack(long now) {
        while (!restarts.isEmpty() && now - restarts.peekFirst() >= WINDOW_NANOS) restarts.removeFirst();
        if (restarts.size() < MOST_RESTARTS) {
            restarts.addLast(now);
            silentSince = null;
            panel.restart();
        } else if (!gaveUp) {
            gaveUp = true;
            logger.severe("The built-in panel stopped answering again after " + MOST_RESTARTS
                    + " restarts within an hour. Restart the Minecraft server to bring it back.");
        }
    }

    interface Panel {
        boolean shouldAnswer();

        boolean answers();

        void restart();
    }
}
