package gg.modl.backend.ai.capability;

import java.util.Optional;
import java.util.concurrent.Semaphore;

public final class CapabilityProbeGate {
    public static final int CONCURRENT_PROBES = 2;

    private final Semaphore probes = new Semaphore(CONCURRENT_PROBES);

    public Optional<Entry> tryEnter() {
        return probes.tryAcquire() ? Optional.of(new Entry()) : Optional.empty();
    }

    public final class Entry implements AutoCloseable {
        private boolean closed;

        private Entry() {
        }

        @Override
        public synchronized void close() {
            if (!closed) {
                closed = true;
                probes.release();
            }
        }
    }
}
