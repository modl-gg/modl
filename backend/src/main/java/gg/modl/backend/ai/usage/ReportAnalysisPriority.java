package gg.modl.backend.ai.usage;

import java.time.Duration;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class ReportAnalysisPriority {
    private final SortedSet<Long> open = new TreeSet<>();
    private long next;

    public synchronized Claim claim() {
        long number = next++;
        open.add(number);
        return new Claim(number);
    }

    public synchronized void awaitOpenClaims(Duration longest) throws InterruptedException {
        long arrival = next;
        long deadline = System.nanoTime() + longest.toNanos();
        while (!open.headSet(arrival).isEmpty()) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return;
            }
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
    }

    private synchronized void release(long number) {
        open.remove(number);
        notifyAll();
    }

    public final class Claim implements AutoCloseable {
        private final long number;

        private Claim(long number) {
            this.number = number;
        }

        @Override
        public void close() {
            release(number);
        }
    }
}
