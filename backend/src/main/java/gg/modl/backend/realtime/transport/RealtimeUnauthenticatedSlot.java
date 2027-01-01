package gg.modl.backend.realtime.transport;

import gg.modl.backend.realtime.rate.RealtimeUnauthenticatedConnectionLimiter;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

public final class RealtimeUnauthenticatedSlot {
    private final AtomicReference<Stage> stage = new AtomicReference<>(Stage.UPGRADING);
    private final @Nullable String clientIp;
    private volatile Runnable whenGivingWay = () -> { };

    public RealtimeUnauthenticatedSlot(@Nullable String clientIp) {
        this.clientIp = clientIp;
    }

    static void opened(@Nullable Map<String, Object> sessionAttributes, RealtimeUnauthenticatedConnectionLimiter limiter, Runnable close) {
        RealtimeUnauthenticatedSlot slot = in(sessionAttributes);
        if (slot != null) {
            slot.open(limiter, close);
        }
    }

    private void open(RealtimeUnauthenticatedConnectionLimiter limiter, Runnable close) {
        whenGivingWay = close;
        if (stage.compareAndSet(Stage.UPGRADING, Stage.OPEN)) {
            limiter.opened(this, clientIp);
        }
    }

    public void giveWay() {
        whenGivingWay.run();
    }

    public static void release(@Nullable Map<String, Object> sessionAttributes, RealtimeUnauthenticatedConnectionLimiter limiter) {
        RealtimeUnauthenticatedSlot slot = in(sessionAttributes);
        if (slot != null) {
            slot.releaseOnce(limiter);
        }
    }

    public boolean releaseOnce(RealtimeUnauthenticatedConnectionLimiter limiter) {
        if (stage.getAndSet(Stage.RELEASED) == Stage.RELEASED) {
            return false;
        }
        limiter.closed(this);
        limiter.release(clientIp);
        return true;
    }

    public void releaseUnlessOpened(RealtimeUnauthenticatedConnectionLimiter limiter) {
        if (stage.compareAndSet(Stage.UPGRADING, Stage.RELEASED)) {
            limiter.release(clientIp);
        }
    }

    private static @Nullable RealtimeUnauthenticatedSlot in(@Nullable Map<String, Object> sessionAttributes) {
        return sessionAttributes != null
            && sessionAttributes.get(RealtimeSessionAttributes.UNAUTHENTICATED_SLOT) instanceof RealtimeUnauthenticatedSlot slot
            ? slot : null;
    }

    private enum Stage {
        UPGRADING,
        OPEN,
        RELEASED
    }
}
