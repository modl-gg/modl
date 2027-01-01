package gg.modl.backend.infrastructure.overload;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class MemoryBudget {
    private static final long BYTES_PER_MEBIBYTE = 1024L * 1024;
    static final long SMALLEST = 16 * BYTES_PER_MEBIBYTE;
    static final long LARGEST = 256 * BYTES_PER_MEBIBYTE;
    private static final int HEAP_SHARE = 16;
    private static final int PERCENT = 100;
    private static final Duration PATIENCE = Duration.ofSeconds(3);

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition givenBack = lock.newCondition();
    private final long capacity;
    private final Duration patience;
    private final Map<RequestLane, Long> usedByLane = new EnumMap<>(RequestLane.class);
    private long used;

    @Autowired
    public MemoryBudget() {
        this(capacityFor(Runtime.getRuntime().maxMemory()));
    }

    MemoryBudget(long capacity) {
        this(capacity, PATIENCE);
    }

    MemoryBudget(long capacity, Duration patience) {
        this.capacity = capacity;
        this.patience = patience;
    }

    static long capacityFor(long maxHeap) {
        return Math.clamp(maxHeap / HEAP_SHARE, SMALLEST, LARGEST);
    }

    MemoryLease lease(RequestLane lane) {
        return new MemoryLease(this, lane);
    }

    long shareOf(RequestLane lane) {
        return capacity * lane.getMemoryPercent() / PERCENT;
    }

    boolean take(RequestLane lane, long bytes, boolean waits) {
        long waiting = waits ? patience.toNanos() : 0;
        lock.lock();
        try {
            while (!fits(lane, bytes)) {
                if (waiting <= 0) {
                    return false;
                }
                waiting = givenBack.awaitNanos(waiting);
            }
            add(lane, bytes);
            return true;
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            lock.unlock();
        }
    }

    void takeRegardless(RequestLane lane, long bytes) {
        lock.lock();
        try {
            add(lane, bytes);
        } finally {
            lock.unlock();
        }
    }

    void giveBack(RequestLane lane, long bytes) {
        lock.lock();
        try {
            add(lane, -bytes);
            givenBack.signalAll();
        } finally {
            lock.unlock();
        }
    }

    long used() {
        lock.lock();
        try {
            return used;
        } finally {
            lock.unlock();
        }
    }

    private boolean fits(RequestLane lane, long bytes) {
        return used + bytes <= capacity && usedByLane.getOrDefault(lane, 0L) + bytes <= shareOf(lane);
    }

    private void add(RequestLane lane, long bytes) {
        used += bytes;
        usedByLane.merge(lane, bytes, Long::sum);
    }
}
