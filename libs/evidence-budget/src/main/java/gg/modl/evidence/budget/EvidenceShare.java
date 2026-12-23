package gg.modl.evidence.budget;

import java.util.concurrent.atomic.AtomicLong;

public final class EvidenceShare {
    private static final long LOW_WATER_PERCENT = 90;

    private final EvidenceMemoryBudget budget;
    private final EvidenceKind kind;
    private final AtomicLong liveBytes = new AtomicLong();
    private final AtomicLong reservedBytes = new AtomicLong();
    private volatile long requestedBytes;
    private volatile long limitBytes;

    EvidenceShare(EvidenceMemoryBudget budget, EvidenceKind kind) {
        this.budget = budget;
        this.kind = kind;
    }

    public EvidenceKind kind() {
        return kind;
    }

    public void request(long bytes) {
        budget.request(this, bytes);
    }

    void requested(long bytes) {
        requestedBytes = bytes;
    }

    void limit(long bytes) {
        limitBytes = bytes;
    }

    public long requestedBytes() {
        return requestedBytes;
    }

    public long limitBytes() {
        return limitBytes;
    }

    public boolean clamped() {
        return limitBytes < requestedBytes;
    }

    public void reserve(long bytes) {
        liveBytes.addAndGet(bytes);
    }

    public void release(long bytes) {
        liveBytes.addAndGet(-bytes);
    }

    public boolean reserveSnapshot(long bytes) {
        while (true) {
            long reserved = reservedBytes.get();
            if (reserved + bytes > limitBytes) return false;
            if (reservedBytes.compareAndSet(reserved, reserved + bytes)) return true;
        }
    }

    public boolean reserveWithinLimit(long bytes) {
        while (true) {
            long reserved = reservedBytes.get();
            if (liveBytes.get() + reserved + bytes > limitBytes) return false;
            if (reservedBytes.compareAndSet(reserved, reserved + bytes)) return true;
        }
    }

    public void adopt(long bytes) {
        liveBytes.addAndGet(-bytes);
        reservedBytes.addAndGet(bytes);
    }

    public void releaseSnapshot(long bytes) {
        reservedBytes.addAndGet(-bytes);
    }

    public long liveBytes() {
        return liveBytes.get();
    }

    public long reservedBytes() {
        return reservedBytes.get();
    }

    public long usedBytes() {
        return liveBytes.get() + reservedBytes.get();
    }

    public boolean exceeded() {
        return usedBytes() > limitBytes;
    }

    public boolean admits(int holdersAfterStart, long minBytesPerHolder) {
        long available = limitBytes - reservedBytes.get();
        return available / Math.max(1, holdersAfterStart) >= minBytesPerHolder;
    }

    public double keepFraction() {
        long live = liveBytes.get();
        if (live <= 0) return 1.0;
        long room = lowWater(Math.max(0L, limitBytes - reservedBytes.get()));
        return room >= live ? 1.0 : (double) room / live;
    }

    private static long lowWater(long available) {
        return available / 100 * LOW_WATER_PERCENT + available % 100 * LOW_WATER_PERCENT / 100;
    }
}
