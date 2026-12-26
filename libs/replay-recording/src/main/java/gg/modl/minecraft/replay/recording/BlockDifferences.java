package gg.modl.minecraft.replay.recording;

import gg.modl.minecraft.replay.format.ReplayLimits;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

final class BlockDifferences {
    private static final int INITIAL_CAPACITY = 16;

    private long[] positions = new long[INITIAL_CAPACITY];
    private int[] states = new int[INITIAL_CAPACITY];
    private int size;

    private BlockDifferences() {
    }

    static BlockDifferences between(DecodedColumn before, DecodedColumn after, Iterable<Integer> sectionYs) {
        BlockDifferences differences = new BlockDifferences();
        for (int sectionY : sectionYs) {
            if (before.holdsSection(sectionY)) differences.addSection(before, after, sectionY);
        }
        return differences;
    }

    int size() {
        return size;
    }

    void forEach(Change change) {
        for (int i = 0; i < size; i++) {
            long position = positions[i];
            change.accept(BlockPositions.x(position), BlockPositions.y(position), BlockPositions.z(position), states[i]);
        }
    }

    private void addSection(DecodedColumn before, DecodedColumn after, int sectionY) {
        DecodedSection old = before.section(sectionY);
        DecodedSection current = after.section(sectionY);
        int baseX = after.chunkX() << 4;
        int baseY = sectionY << 4;
        int baseZ = after.chunkZ() << 4;
        for (int localY = 0; localY < ReplayLimits.SECTION_BLOCKS_PER_AXIS; localY++) {
            for (int localZ = 0; localZ < ReplayLimits.SECTION_BLOCKS_PER_AXIS; localZ++) {
                for (int localX = 0; localX < ReplayLimits.SECTION_BLOCKS_PER_AXIS; localX++) {
                    int index = ReplayLimits.sectionBlock(localX, localY, localZ);
                    int state = stateAt(current, index);
                    if (state != stateAt(old, index)) add(BlockPositions.pack(baseX | localX, baseY | localY, baseZ | localZ), state);
                }
            }
        }
    }

    private void add(long position, int state) {
        if (size == positions.length) {
            positions = Arrays.copyOf(positions, size * 2);
            states = Arrays.copyOf(states, size * 2);
        }
        positions[size] = position;
        states[size++] = state;
    }

    private static int stateAt(@Nullable DecodedSection section, int index) {
        return section == null ? 0 : section.stateAt(index);
    }

    interface Change {
        void accept(int x, int y, int z, int state);
    }
}
