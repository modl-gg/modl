package gg.modl.evidence.budget;

import java.util.EnumMap;
import java.util.Map;

public final class EvidenceMemoryBudget {
    public static final int HEAP_SHARE_DIVISOR = 4;

    private final long clampBytes;
    private final Map<EvidenceKind, EvidenceShare> shares = new EnumMap<>(EvidenceKind.class);

    private EvidenceMemoryBudget(long clampBytes) {
        this.clampBytes = clampBytes;
    }

    public static EvidenceMemoryBudget forHeap(long maxHeapBytes) {
        return new EvidenceMemoryBudget(Math.max(0L, maxHeapBytes / HEAP_SHARE_DIVISOR));
    }

    public static EvidenceMemoryBudget unclamped() {
        return new EvidenceMemoryBudget(Long.MAX_VALUE);
    }

    public synchronized EvidenceShare share(EvidenceKind kind, long requestedBytes) {
        EvidenceShare share = shares.get(kind);
        if (share == null) {
            share = new EvidenceShare(this, kind);
            shares.put(kind, share);
        }
        share.requested(Math.max(0L, requestedBytes));
        regrant();
        return share;
    }

    synchronized void request(EvidenceShare share, long requestedBytes) {
        share.requested(Math.max(0L, requestedBytes));
        regrant();
    }

    public long clampBytes() {
        return clampBytes;
    }

    public synchronized long grantedBytes() {
        long granted = 0L;
        for (EvidenceShare share : shares.values()) granted = saturatedSum(granted, share.limitBytes());
        return granted;
    }

    private void regrant() {
        long requested = 0L;
        for (EvidenceShare share : shares.values()) requested = saturatedSum(requested, share.requestedBytes());
        for (EvidenceShare share : shares.values()) share.limit(granted(share.requestedBytes(), requested));
    }

    private long granted(long shareRequest, long totalRequest) {
        if (totalRequest <= clampBytes) return shareRequest;
        return (long) Math.floor((double) shareRequest / totalRequest * clampBytes);
    }

    private static long saturatedSum(long a, long b) {
        long sum = a + b;
        return sum < 0L ? Long.MAX_VALUE : sum;
    }
}
