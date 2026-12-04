package gg.modl.minecraft.replay.recording;

import java.util.Arrays;

final class TimedOverlay {
    private static final long EMPTY = Long.MIN_VALUE;
    private static final long BYTES_PER_SLOT = 20L;

    private long[] positions;
    private int[] states;
    private long[] times;
    private int size;

    TimedOverlay() {
        positions = new long[16];
        states = new int[16];
        times = new long[16];
        Arrays.fill(positions, EMPTY);
    }

    int size() {
        return size;
    }

    void put(long position, int state, long time) {
        if ((size + 1) * 2 > positions.length) grow();
        int slot = slotOf(positions, position);
        if (positions[slot] == EMPTY) {
            positions[slot] = position;
            size++;
        }
        states[slot] = state;
        times[slot] = time;
    }

    void forEach(Entry consumer) {
        for (int i = 0; i < positions.length; i++) {
            if (positions[i] != EMPTY) consumer.accept(positions[i], states[i], times[i]);
        }
    }

    TimedOverlay copy() {
        TimedOverlay copy = new TimedOverlay();
        copy.positions = positions.clone();
        copy.states = states.clone();
        copy.times = times.clone();
        copy.size = size;
        return copy;
    }

    long estimatedBytes() {
        return positions.length * BYTES_PER_SLOT;
    }

    private void grow() {
        long[] oldPositions = positions;
        int[] oldStates = states;
        long[] oldTimes = times;
        positions = new long[oldPositions.length * 2];
        states = new int[oldPositions.length * 2];
        times = new long[oldPositions.length * 2];
        Arrays.fill(positions, EMPTY);
        for (int i = 0; i < oldPositions.length; i++) {
            if (oldPositions[i] == EMPTY) continue;
            int slot = slotOf(positions, oldPositions[i]);
            positions[slot] = oldPositions[i];
            states[slot] = oldStates[i];
            times[slot] = oldTimes[i];
        }
    }

    private static int slotOf(long[] table, long position) {
        int mask = table.length - 1;
        int slot = (int) (mix(position) & mask);
        while (table[slot] != EMPTY && table[slot] != position) slot = (slot + 1) & mask;
        return slot;
    }

    private static long mix(long position) {
        long h = position * 0x9E3779B97F4A7C15L;
        return h ^ (h >>> 32);
    }

    interface Entry {
        void accept(long position, int state, long time);
    }
}
