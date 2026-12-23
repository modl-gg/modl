package gg.modl.backend.ai.capability;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public final class AdaptiveConcurrency {
    static final int MAX_WAITING = 32;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition released = lock.newCondition();
    private int active;
    private int waiting;
    private int ceiling = Integer.MAX_VALUE;
    private int lastLimit = 1;

    public Optional<Permit> tryAcquire(int configured) {
        return acquire(configured, Duration.ZERO);
    }

    public Optional<Permit> acquire(int configured, Duration maxWait) {
        lock.lock();
        try {
            resize(configured);
            if (active < limit(configured)) {
                active++;
                return Optional.of(new Permit());
            }
            if (maxWait.isZero() || maxWait.isNegative() || waiting >= MAX_WAITING) {
                return Optional.empty();
            }
            return awaitSlot(configured, maxWait);
        } finally {
            lock.unlock();
        }
    }

    public void backOff(int configured) {
        lock.lock();
        try {
            ceiling = Math.max(1, limit(configured) / 2);
        } finally {
            lock.unlock();
        }
    }

    public void recover(int configured) {
        lock.lock();
        try {
            if (ceiling < configured) {
                ceiling++;
            }
            if (ceiling >= configured) {
                ceiling = Integer.MAX_VALUE;
            }
            resize(configured);
        } finally {
            lock.unlock();
        }
    }

    public void reset() {
        lock.lock();
        try {
            ceiling = Integer.MAX_VALUE;
            released.signalAll();
        } finally {
            lock.unlock();
        }
    }

    public int limit(int configured) {
        lock.lock();
        try {
            return Math.max(1, Math.min(configured, ceiling));
        } finally {
            lock.unlock();
        }
    }

    int active() {
        lock.lock();
        try {
            return active;
        } finally {
            lock.unlock();
        }
    }

    int waiting() {
        lock.lock();
        try {
            return waiting;
        } finally {
            lock.unlock();
        }
    }

    private Optional<Permit> awaitSlot(int configured, Duration maxWait) {
        waiting++;
        try {
            long remaining = maxWait.toNanos();
            while (active >= limit(configured)) {
                if (remaining <= 0) {
                    return Optional.empty();
                }
                remaining = released.awaitNanos(remaining);
            }
            active++;
            return Optional.of(new Permit());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            waiting--;
        }
    }

    private void resize(int configured) {
        int next = limit(configured);
        if (next > lastLimit) {
            released.signalAll();
        }
        lastLimit = next;
    }

    private void release() {
        lock.lock();
        try {
            active = Math.max(0, active - 1);
            released.signal();
        } finally {
            lock.unlock();
        }
    }

    public final class Permit implements AutoCloseable {
        private boolean closed;

        private Permit() {
        }

        @Override
        public void close() {
            synchronized (this) {
                if (closed) {
                    return;
                }
                closed = true;
            }
            release();
        }
    }
}
