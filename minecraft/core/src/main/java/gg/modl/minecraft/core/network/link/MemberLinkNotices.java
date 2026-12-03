package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.connection.PanelLocations;
import gg.modl.minecraft.core.connection.WikiPages;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

final class MemberLinkNotices {
    static final long LOST_NOTICE_DELAY_MILLIS = 10_000;
    static final long FIRST_CONNECT_NOTICE_DELAY_MILLIS = 15_000;

    private final ScheduledExecutorService scheduler;
    private final PluginLogger logger;
    private final String url;
    private final Supplier<String> serverName;
    private @Nullable ScheduledFuture<?> pendingFirstConnectNotice;
    private @Nullable ScheduledFuture<?> pendingLostNotice;
    private boolean announced;
    private volatile boolean stopped;

    MemberLinkNotices(ScheduledExecutorService scheduler, PluginLogger logger, String url, Supplier<String> serverName) {
        this.scheduler = scheduler;
        this.logger = logger;
        this.url = url;
        this.serverName = serverName;
    }

    static String connectedNotice(String url, String name) {
        String named = name == null || name.isEmpty() ? "" : " as " + name;
        return "[network] Connected to the modl network at " + url + named + ".";
    }

    static String lostNotice() {
        return "[network] Lost the connection to the modl network; keeping the current staff state and reconnecting.";
    }

    static String websocketNotice(String url, String cause) {
        return "[network] The modl server at " + url + " accepted the key but its websocket could not be opened ("
                + cause + "). If a reverse proxy sits in front of the panel, allow websocket upgrades (see "
                + WikiPages.HTTPS_AND_REVERSE_PROXY + ").";
    }

    static String replacedNotice(String name) {
        String named = name == null || name.isEmpty() ? "" : " as " + name;
        return "[network] Another server connected to the modl network" + named + " with this server key, so this server was "
                + "disconnected; reconnecting in " + TimeUnit.MILLISECONDS.toSeconds(RealtimeConnection.SESSION_REPLACED_RECONNECT_DELAY_MS)
                + " seconds. Give every server its own key (" + PanelLocations.ADD_SERVER + ").";
    }

    void start() {
        onScheduler(() -> pendingFirstConnectNotice = schedule(this::firstConnectTimedOut, FIRST_CONNECT_NOTICE_DELAY_MILLIS));
    }

    void connected() {
        onScheduler(() -> {
            cancelPending();
            if (announced) return;
            announced = true;
            logger.info(connectedNotice(url, serverName.get()));
        });
    }

    void disconnected() {
        onScheduler(() -> {
            if (!announced || pendingLostNotice != null) return;
            pendingLostNotice = schedule(this::connectionLost, LOST_NOTICE_DELAY_MILLIS);
        });
    }

    void replaced() {
        onScheduler(() -> {
            cancelPending();
            announced = false;
            logger.warning(replacedNotice(serverName.get()));
        });
    }

    void stop() {
        stopped = true;
        try {
            scheduler.execute(this::cancelPending);
        } catch (RejectedExecutionException stopping) {
            cancelPending();
        }
    }

    private void firstConnectTimedOut() {
        pendingFirstConnectNotice = null;
        if (stopped || announced) return;
        logger.warning(websocketNotice(url, "no answer within "
                + TimeUnit.MILLISECONDS.toSeconds(FIRST_CONNECT_NOTICE_DELAY_MILLIS) + " seconds"));
    }

    private void connectionLost() {
        pendingLostNotice = null;
        if (stopped || !announced) return;
        announced = false;
        logger.warning(lostNotice());
    }

    private void cancelPending() {
        if (pendingFirstConnectNotice != null) pendingFirstConnectNotice.cancel(false);
        if (pendingLostNotice != null) pendingLostNotice.cancel(false);
        pendingFirstConnectNotice = null;
        pendingLostNotice = null;
    }

    private void onScheduler(Runnable step) {
        try {
            scheduler.execute(() -> {
                if (!stopped) step.run();
            });
        } catch (RejectedExecutionException stopping) {
            logger.debug("[network] Dropped a link notice because the scheduler is stopping");
        }
    }

    private @Nullable ScheduledFuture<?> schedule(Runnable task, long delayMillis) {
        try {
            return scheduler.schedule(task, delayMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException stopping) {
            return null;
        }
    }
}
