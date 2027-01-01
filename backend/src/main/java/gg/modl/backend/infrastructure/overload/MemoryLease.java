package gg.modl.backend.infrastructure.overload;

public final class MemoryLease implements AutoCloseable {
    static final long ALWAYS_GRANTED = 64L * 1024;

    private final MemoryBudget budget;
    private final RequestLane lane;
    private long wanted;
    private long held;

    MemoryLease(MemoryBudget budget, RequestLane lane) {
        this.budget = budget;
        this.lane = lane;
    }

    boolean reserve(long bytes) {
        return reserve(bytes, lane.waitsForMemory());
    }

    boolean reserveAtOnce(long bytes) {
        return reserve(bytes, false);
    }

    private boolean reserve(long bytes, boolean waits) {
        if (lane.neverRunsOutOfMemoryBudget() || wanted + bytes <= ALWAYS_GRANTED) {
            reserveRegardless(bytes);
            return true;
        }
        long target = Math.min(wanted + bytes, budget.shareOf(lane));
        long missing = Math.max(0, target - held);
        if (!budget.take(lane, missing, waits)) {
            return false;
        }
        wanted += bytes;
        held += missing;
        return true;
    }

    void reserveRegardless(long bytes) {
        budget.takeRegardless(lane, bytes);
        wanted += bytes;
        held += bytes;
    }

    @Override
    public void close() {
        budget.giveBack(lane, held);
        wanted = 0;
        held = 0;
    }
}
