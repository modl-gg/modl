package gg.modl.evidence.budget;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MemoryLeases {
    private final EvidenceShare share;
    private final List<Lease> leases = new ArrayList<>();

    public MemoryLeases(EvidenceShare share) {
        this.share = share;
    }

    public EvidenceShare share() {
        return share;
    }

    public void charge(long bytes) {
        share.reserve(bytes);
    }

    public void free(long bytes) {
        share.release(bytes);
    }

    public void adjust(long delta) {
        if (delta >= 0) charge(delta);
        else free(-delta);
    }

    public synchronized boolean hasLeases() {
        return !leases.isEmpty();
    }

    public synchronized void freeShared(Object resource, long bytes) {
        for (Lease lease : leases) {
            if (lease.adopt(resource, bytes)) {
                share.adopt(bytes);
                return;
            }
        }
        share.release(bytes);
    }

    public @Nullable Lease lease(Set<Object> pinned, long exclusiveBytes) {
        if (!share.reserveSnapshot(exclusiveBytes)) return null;
        Lease lease = new Lease(pinned, exclusiveBytes);
        synchronized (this) {
            leases.add(lease);
        }
        return lease;
    }

    public synchronized void release(Lease lease) {
        if (!leases.remove(lease)) return;
        share.releaseSnapshot(lease.exclusiveBytes);
        for (Map.Entry<Object, Long> adopted : lease.adopted.entrySet()) {
            if (!handOver(adopted.getKey(), adopted.getValue())) share.releaseSnapshot(adopted.getValue());
        }
    }

    private boolean handOver(Object resource, long bytes) {
        for (Lease other : leases) {
            if (other.adopt(resource, bytes)) return true;
        }
        return false;
    }

    public static Set<Object> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    public static final class Lease {
        private final Set<Object> pinned;
        private final IdentityHashMap<Object, Long> adopted = new IdentityHashMap<>();
        private final long exclusiveBytes;

        private Lease(Set<Object> pinned, long exclusiveBytes) {
            this.pinned = pinned;
            this.exclusiveBytes = exclusiveBytes;
        }

        private boolean adopt(Object resource, long bytes) {
            if (!pinned.remove(resource)) return false;
            adopted.put(resource, bytes);
            return true;
        }
    }
}
