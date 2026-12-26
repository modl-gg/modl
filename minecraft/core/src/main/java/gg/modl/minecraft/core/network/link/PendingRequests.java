package gg.modl.minecraft.core.network.link;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

final class PendingRequests<A extends @Nullable Object> {
    static final int MAX_PENDING = 256;

    private final ScheduledExecutorService scheduler;
    private final Map<String, Waiting<A>> waitingById = new HashMap<>();

    PendingRequests(ScheduledExecutorService scheduler) {
        this.scheduler = scheduler;
    }

    CompletableFuture<A> submit(String requestId, long timeoutMillis, A timedOut, A notSent, BooleanSupplier send) {
        Waiting<A> waiting = new Waiting<>();
        if (!admit(requestId, waiting)) return CompletableFuture.completedFuture(notSent);
        try {
            waiting.expireWith(scheduler.schedule(() -> answer(requestId, timedOut), timeoutMillis, TimeUnit.MILLISECONDS));
            if (!send.getAsBoolean()) answer(requestId, notSent);
        } catch (RuntimeException unsent) {
            answer(requestId, notSent);
        }
        return waiting.result;
    }

    void answer(String requestId, A value) {
        Waiting<A> waiting;
        synchronized (waitingById) {
            waiting = waitingById.remove(requestId);
        }
        if (waiting != null) waiting.complete(value);
    }

    void failAll(A value) {
        Iterable<Waiting<A>> abandoned;
        synchronized (waitingById) {
            abandoned = new ArrayList<>(waitingById.values());
            waitingById.clear();
        }
        for (Waiting<A> waiting : abandoned) waiting.complete(value);
    }

    private boolean admit(String requestId, Waiting<A> waiting) {
        synchronized (waitingById) {
            if (waitingById.size() >= MAX_PENDING) return false;
            waitingById.put(requestId, waiting);
            return true;
        }
    }

    private static final class Waiting<A extends @Nullable Object> {
        private final CompletableFuture<A> result = new CompletableFuture<>();
        private @Nullable ScheduledFuture<?> timeout;
        private boolean answered;

        private synchronized void expireWith(ScheduledFuture<?> scheduled) {
            timeout = scheduled;
            if (answered) scheduled.cancel(false);
        }

        private void complete(A value) {
            synchronized (this) {
                answered = true;
                ScheduledFuture<?> scheduled = timeout;
                if (scheduled != null) scheduled.cancel(false);
            }
            result.complete(value);
        }
    }
}
