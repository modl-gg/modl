package gg.modl.backend.ai.capability;

import java.util.Optional;

public final class AdaptiveConcurrency {
    private int active;
    private int ceiling = Integer.MAX_VALUE;

    public synchronized Optional<Permit> tryAcquire(int configured) {
        int limit = limit(configured);
        if (active >= limit) {
            return Optional.empty();
        }
        active++;
        return Optional.of(new Permit());
    }

    public synchronized void backOff(int configured) {
        ceiling = Math.max(1, limit(configured) / 2);
    }

    public synchronized void recover(int configured) {
        if (ceiling < configured) {
            ceiling++;
        }
        if (ceiling >= configured) {
            ceiling = Integer.MAX_VALUE;
        }
    }

    public synchronized int limit(int configured) {
        return Math.max(1, Math.min(configured, ceiling));
    }

    synchronized int active() {
        return active;
    }

    private synchronized void release() {
        active = Math.max(0, active - 1);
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
