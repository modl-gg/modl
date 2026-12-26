package gg.modl.backend.infrastructure.net;

import java.time.Duration;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;

public final class RequestDeadline implements AutoCloseable {
    private static final String THREAD_NAME = "modl-request-deadline";

    private final HttpUriRequestBase request;
    private final long endsAt;
    private final Thread watchdog;
    private boolean passed;
    private boolean closed;

    private RequestDeadline(HttpUriRequestBase request, Duration budget) {
        this.request = request;
        this.endsAt = System.nanoTime() + budget.toNanos();
        this.watchdog = Thread.ofVirtual().name(THREAD_NAME).unstarted(this::abortWhenPassed);
    }

    public static RequestDeadline start(HttpUriRequestBase request, Duration budget) {
        RequestDeadline deadline = new RequestDeadline(request, budget);
        deadline.watchdog.start();
        return deadline;
    }

    public Duration remaining() {
        return Duration.ofNanos(Math.max(0, endsAt - System.nanoTime()));
    }

    public synchronized boolean passed() {
        return passed;
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
        }
        watchdog.interrupt();
    }

    private void abortWhenPassed() {
        try {
            Thread.sleep(remaining());
            abort();
        } catch (InterruptedException finished) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void abort() {
        if (closed) {
            return;
        }
        passed = true;
        request.abort();
    }
}
