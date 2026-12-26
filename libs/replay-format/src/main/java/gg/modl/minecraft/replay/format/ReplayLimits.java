package gg.modl.minecraft.replay.format;

public final class ReplayLimits {
    public static final long MAX_COMPRESSED_BYTES = 10L * 1024 * 1024;
    public static final long MAX_UNCOMPRESSED_BYTES = 256L * 1024 * 1024;
    public static final int MAX_FRAME_BYTES = 4 * 1024 * 1024;
    public static final int MAX_SECTIONS = 65_536;
    public static final long MAX_EVENTS = 2_000_000L;
    public static final int MAX_KEYFRAMES = 4_096;
    public static final int MAX_SNAPSHOT_ENTRIES = 1_000_000;
    public static final int MAX_BLOCK_STATES = 131_072;
    public static final int MAX_STRINGS = 131_072;
    public static final int MAX_BLOCK_ENTITIES = 65_536;
    public static final long MAX_WORLD_BYTES = 256L * 1024 * 1024;
    public static final int MAX_COMPACT_STATE = 0xFFFF;
    public static final int MAX_SECTION_XZ = (1 << 21) - 1;
    public static final int MAX_SECTION_Y = (1 << 8) - 1;
    public static final int MAX_DIMENSION_HEIGHT = 4_096;
    public static final int SECTION_BLOCKS_PER_AXIS = 16;
    public static final int SECTION_BLOCK_X_STRIDE = 1;
    public static final int SECTION_BLOCK_Z_STRIDE = SECTION_BLOCKS_PER_AXIS;
    public static final int SECTION_BLOCK_Y_STRIDE = SECTION_BLOCKS_PER_AXIS * SECTION_BLOCKS_PER_AXIS;
    public static final int SECTION_STATES = SECTION_BLOCK_Y_STRIDE * SECTION_BLOCKS_PER_AXIS;
    public static final int SECTION_LIGHT_BYTES = SECTION_STATES / 2;
    public static final int BIOME_CELLS_PER_AXIS = 4;
    public static final int BIOME_CELL_X_STRIDE = 1;
    public static final int BIOME_CELL_Z_STRIDE = BIOME_CELLS_PER_AXIS;
    public static final int BIOME_CELL_Y_STRIDE = BIOME_CELLS_PER_AXIS * BIOME_CELLS_PER_AXIS;
    public static final int BIOME_CELLS = BIOME_CELL_Y_STRIDE * BIOME_CELLS_PER_AXIS;

    private ReplayLimits() {
    }

    public static int sectionBlock(int localX, int localY, int localZ) {
        return localY * SECTION_BLOCK_Y_STRIDE + localZ * SECTION_BLOCK_Z_STRIDE + localX * SECTION_BLOCK_X_STRIDE;
    }

    public static int sectionOf(int blockCoordinate) {
        return Math.floorDiv(blockCoordinate, SECTION_BLOCKS_PER_AXIS);
    }

    public static int biomeCell(int cellX, int cellY, int cellZ) {
        return cellY * BIOME_CELL_Y_STRIDE + cellZ * BIOME_CELL_Z_STRIDE + cellX * BIOME_CELL_X_STRIDE;
    }
}
