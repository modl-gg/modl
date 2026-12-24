package gg.modl.voice.recording;

import org.jspecify.annotations.Nullable;

final class SpeakerRing {
    static final int HEADER_BYTES = 11;
    static final long MAX_BYTES_PER_SECOND = 16L * 1024;

    enum Append {
        APPENDED,
        NO_ROOM,
        RELEASED
    }

    private final SlabPool pool;
    private @Nullable Slab[] slabs;
    private int[] used;
    private int head;
    private int count;
    private int headOffset;
    private long windowMs;
    private int maxSlabs;
    private boolean released;

    SpeakerRing(SlabPool pool, long windowMs) {
        this.pool = pool;
        this.windowMs = windowMs;
        this.maxSlabs = maxSlabs(windowMs);
        this.slabs = new Slab[maxSlabs];
        this.used = new int[maxSlabs];
    }

    static int maxSlabs(long windowMs) {
        long capBytes = Math.max(1L, windowMs / 1000L) * MAX_BYTES_PER_SECOND;
        return (int) Math.max(2L, (capBytes + Slab.BYTES - 1) / Slab.BYTES + 1);
    }

    synchronized void window(long windowMs) {
        this.windowMs = windowMs;
        int wanted = maxSlabs(windowMs);
        while (count > wanted) dropHead();
        @Nullable Slab[] resized = new Slab[wanted];
        int[] resizedUsed = new int[wanted];
        for (int i = 0; i < count; i++) {
            resized[i] = slabs[(head + i) % slabs.length];
            resizedUsed[i] = used[(head + i) % slabs.length];
        }
        slabs = resized;
        used = resizedUsed;
        head = 0;
        maxSlabs = wanted;
    }

    synchronized Append append(long nowMs, int flags, byte[] data, int offset, int length) {
        return append(nowMs, flags, data, offset, length, false);
    }

    synchronized Append appendOverOldest(long nowMs, int flags, byte[] data, int offset, int length) {
        return append(nowMs, flags, data, offset, length, true);
    }

    private Append append(long nowMs, int flags, byte[] data, int offset, int length, boolean overOldest) {
        if (released) return Append.RELEASED;
        evict(nowMs - windowMs);
        int needed = HEADER_BYTES + length;
        if (count == 0 || used[tail()] + needed > Slab.BYTES) {
            if (count == maxSlabs) dropHead();
            Slab slab = pool.acquire();
            if (slab == null && overOldest) slab = reuseHead();
            if (slab == null) return Append.NO_ROOM;
            int index = (head + count) % slabs.length;
            slabs[index] = slab;
            used[index] = 0;
            count++;
        }
        int index = tail();
        byte[] bytes = slab(index).bytes;
        int position = used[index];
        putLong(bytes, position, nowMs);
        bytes[position + 8] = (byte) length;
        bytes[position + 9] = (byte) (length >>> 8);
        bytes[position + 10] = (byte) flags;
        System.arraycopy(data, offset, bytes, position + HEADER_BYTES, length);
        used[index] = position + needed;
        return Append.APPENDED;
    }

    synchronized void evict(long cutoffMs) {
        while (count > 0) {
            if (headOffset >= used[head]) {
                dropHead();
                continue;
            }
            byte[] bytes = slab(head).bytes;
            if (getLong(bytes, headOffset) >= cutoffMs) return;
            headOffset += HEADER_BYTES + length(bytes, headOffset);
        }
    }

    synchronized void releaseAll() {
        released = true;
        while (count > 0) dropHead();
    }

    synchronized boolean empty() {
        return count == 0 || (count == 1 && headOffset >= used[head]);
    }

    synchronized long retainedBytes() {
        return (long) count * Slab.BYTES;
    }

    synchronized int slabCount() {
        return count;
    }

    synchronized boolean canGiveUpOldest() {
        return count > 1 && !pool.pinned(slab(head));
    }

    synchronized boolean giveUpOldest() {
        if (!canGiveUpOldest()) return false;
        dropHead();
        return true;
    }

    synchronized long freeableBytes() {
        long freeable = 0;
        for (int i = 0; i < count; i++) {
            if (!pool.pinned(slab((head + i) % slabs.length))) freeable += Slab.BYTES;
        }
        return freeable;
    }

    synchronized void visit(long fromMs, long toMs, RecordVisitor visitor) {
        for (int i = 0; i < count; i++) {
            int index = (head + i) % slabs.length;
            visitSlab(slab(index).bytes, i == 0 ? headOffset : 0, used[index], fromMs, toMs, visitor);
        }
    }

    synchronized @Nullable RingSnapshot snapshot(long fromMs, long toMs) {
        if (empty()) return null;
        int first = 0;
        while (first < count - 1 && startsAt(first + 1) < fromMs) first++;
        int end = count;
        while (end > first + 1 && startsAt(end - 1) >= toMs) end--;
        Slab[] pinned = new Slab[end - first];
        int[] ends = new int[end - first];
        for (int i = first; i < end; i++) {
            int index = (head + i) % slabs.length;
            pinned[i - first] = slab(index);
            ends[i - first] = used[index];
            pool.pin(pinned[i - first]);
        }
        return new RingSnapshot(pool, pinned, first == 0 ? headOffset : 0, ends, fromMs, toMs);
    }

    private long startsAt(int position) {
        return getLong(slab((head + position) % slabs.length).bytes, 0);
    }

    static void visitSlab(byte[] bytes, int start, int end, long fromMs, long toMs, RecordVisitor visitor) {
        int position = start;
        while (position < end) {
            long arrival = getLong(bytes, position);
            int length = length(bytes, position);
            if (arrival >= fromMs && arrival < toMs) visitor.record(arrival, bytes[position + 10] & 0xFF, bytes, position + HEADER_BYTES, length);
            position += HEADER_BYTES + length;
        }
    }

    private Slab slab(int index) {
        Slab slab = slabs[index];
        if (slab == null) throw new IllegalStateException("The ring lost slab " + index);
        return slab;
    }

    private int tail() {
        return (head + count - 1) % slabs.length;
    }

    private @Nullable Slab reuseHead() {
        if (count < 2) return null;
        Slab slab = slab(head);
        if (pool.pinned(slab)) return null;
        slabs[head] = null;
        head = (head + 1) % slabs.length;
        headOffset = 0;
        count--;
        return slab;
    }

    private void dropHead() {
        Slab slab = slabs[head];
        slabs[head] = null;
        used[head] = 0;
        head = (head + 1) % slabs.length;
        headOffset = 0;
        count--;
        if (count == 0) head = 0;
        if (slab != null) pool.release(slab);
    }

    private static int length(byte[] bytes, int position) {
        return (bytes[position + 8] & 0xFF) | (bytes[position + 9] & 0xFF) << 8;
    }

    private static void putLong(byte[] bytes, int position, long value) {
        for (int i = 0; i < 8; i++) bytes[position + i] = (byte) (value >>> (8 * i));
    }

    private static long getLong(byte[] bytes, int position) {
        long value = 0;
        for (int i = 7; i >= 0; i--) value = value << 8 | (bytes[position + i] & 0xFFL);
        return value;
    }
}
