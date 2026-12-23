package gg.modl.backend.ai.usage;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class ReportAnalysisPriority {
    private int active;

    public synchronized Claim claim() {
        active++;
        return new Claim();
    }

    public synchronized boolean awaitIdle(Duration longest) throws InterruptedException {
        long deadline = System.nanoTime() + longest.toNanos();
        while (active > 0) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return false;
            }
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
        return true;
    }

    private synchronized void release() {
        active--;
        notifyAll();
    }

    public final class Claim implements AutoCloseable {
        private boolean released;

        private Claim() {
        }

        @Override
        public void close() {
            if (!released) {
                released = true;
                release();
            }
        }
    }
}
