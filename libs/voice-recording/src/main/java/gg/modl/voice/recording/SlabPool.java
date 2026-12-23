package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;

final class SlabPool {
    private final EvidenceShare share;
    private final ArrayDeque<Slab> idle;
    private final int maxIdle;
    private long allocated;
    private long pinnedSlabs;

    SlabPool(EvidenceShare share, int maxIdle) {
        this.share = share;
        this.maxIdle = maxIdle;
        this.idle = new ArrayDeque<>(Math.max(1, maxIdle));
    }

    synchronized @Nullable Slab acquire() {
        Slab slab = idle.pollFirst();
        if (slab != null) return slab;
        if (share.usedBytes() + Slab.BYTES > share.limitBytes()) return null;
        share.reserve(Slab.BYTES);
        allocated++;
        return new Slab();
    }

    synchronized void release(Slab slab) {
        if (slab.pins > 0) {
            slab.released = true;
            return;
        }
        recycle(slab);
    }

    synchronized void pin(Slab slab) {
        if (slab.pins++ == 0) pinnedSlabs++;
    }

    synchronized void unpin(Slab slab) {
        slab.pins--;
        if (slab.pins > 0) return;
        pinnedSlabs--;
        if (slab.released) recycle(slab);
    }

    synchronized boolean pinned(Slab slab) {
        return slab.pins > 0;
    }

    synchronized void trim() {
        while (idle.pollFirst() != null) free();
    }

    synchronized long pinnedBytes() {
        return pinnedSlabs * Slab.BYTES;
    }

    synchronized int idleSlabs() {
        return idle.size();
    }

    synchronized long allocatedSlabs() {
        return allocated;
    }

    private void recycle(Slab slab) {
        slab.released = false;
        if (idle.size() < maxIdle && !share.exceeded()) {
            idle.addFirst(slab);
        } else {
            free();
        }
    }

    private void free() {
        share.release(Slab.BYTES);
        allocated--;
    }
}
