package gg.modl.voice.recording;

final class RingSnapshot {
    private final SlabPool pool;
    private final Slab[] slabs;
    private final int firstOffset;
    private final int[] ends;
    private final long fromMs;
    private final long toMs;
    private boolean released;

    RingSnapshot(SlabPool pool, Slab[] slabs, int firstOffset, int[] ends, long fromMs, long toMs) {
        this.pool = pool;
        this.slabs = slabs;
        this.firstOffset = firstOffset;
        this.ends = ends;
        this.fromMs = fromMs;
        this.toMs = toMs;
    }

    void visit(RecordVisitor visitor) {
        if (released) throw new IllegalStateException("The snapshot was released");
        for (int i = 0; i < slabs.length; i++) SpeakerRing.visitSlab(slabs[i].bytes, i == 0 ? firstOffset : 0, ends[i], fromMs, toMs, visitor);
    }

    long recordBytes() {
        long[] total = {0};
        visit((arrival, flags, data, offset, length) -> total[0] += length);
        return total[0];
    }

    synchronized void release() {
        if (released) return;
        released = true;
        for (Slab slab : slabs) pool.unpin(slab);
    }
}
