package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class BackendLinkWatch implements ConnectionListener, BackendReachability {
    public static final long REALTIME_GRACE_MILLIS = 10_000;

    private final PluginLogger logger;
    private final Supplier<String> url;
    private final LongSupplier clockMillis;
    private boolean realtimeLinked;
    private boolean realtimeEnded;
    private boolean missing;
    private long missingSinceMillis;
    private boolean lostAnnounced;
    private boolean stopped;

    public BackendLinkWatch(PluginLogger logger, Supplier<String> url, LongSupplier clockMillis) {
        this.logger = logger;
        this.url = url;
        this.clockMillis = clockMillis;
    }

    private static String lostNotice(String url) {
        return "Lost the connection to the modl server at " + url + "; reconnecting.";
    }

    private static String restoredNotice(String url) {
        return "Connected to the modl server at " + url + ".";
    }

    @Override
    public void onConnected(boolean first) {
        String notice;
        synchronized (this) {
            if (realtimeEnded) return;
            realtimeLinked = true;
            notice = reachedLocked();
        }
        if (notice != null) logger.info(notice);
    }

    @Override
    public void onDisconnected() {
        String notice;
        synchronized (this) {
            if (!realtimeLinked) return;
            notice = missedLocked(REALTIME_GRACE_MILLIS);
        }
        if (notice != null) logger.warning(notice);
    }

    @Override
    public void onReplaced() {
    }

    @Override
    public synchronized void onTerminated(TerminationReason reason) {
        if (reason != TerminationReason.CREDENTIALS_REJECTED) realtimeEnded = true;
        realtimeLinked = false;
        missing = false;
    }

    @Override
    public void answered() {
        String notice;
        synchronized (this) {
            if (realtimeLinked) return;
            notice = reachedLocked();
        }
        if (notice != null) logger.info(notice);
    }

    @Override
    public void unreachable() {
        String notice;
        synchronized (this) {
            if (realtimeLinked) return;
            notice = missedLocked(0);
        }
        if (notice != null) logger.warning(notice);
    }

    public void refused() {
        String notice;
        synchronized (this) {
            realtimeLinked = false;
            notice = reachedLocked();
        }
        if (notice != null) logger.info(notice);
    }

    public synchronized void stop() {
        stopped = true;
    }

    private @Nullable String reachedLocked() {
        missing = false;
        if (stopped || !lostAnnounced) return null;
        lostAnnounced = false;
        return restoredNotice(url.get());
    }

    private @Nullable String missedLocked(long graceMillis) {
        if (stopped || lostAnnounced) return null;
        long now = clockMillis.getAsLong();
        if (!missing) {
            missing = true;
            missingSinceMillis = now;
        }
        if (now - missingSinceMillis < graceMillis) return null;
        lostAnnounced = true;
        return lostNotice(url.get());
    }
}
