package gg.modl.minecraft.replay.format;

public final class ReplayWorld {
    private ReplayWorld() {
    }

    public static boolean isValidHeight(int height) {
        boolean wholeSections = height != 0 && height % ReplayLimits.SECTION_BLOCKS_PER_AXIS == 0;
        return wholeSections && Integer.compareUnsigned(height, ReplayLimits.MAX_DIMENSION_HEIGHT) <= 0;
    }

    public static void requireValidHeight(int height) throws ReplayFormatException {
        if (!isValidHeight(height)) throw new ReplayFormatException("invalid dimension height");
    }

    public static int largerState(int largest, int state) {
        return Integer.compareUnsigned(state, largest) > 0 ? state : largest;
    }

    static boolean isSectionXzInWorld(int section) {
        return within(section, ReplayLimits.MAX_SECTION_XZ);
    }

    static boolean isSectionYInWorld(int section) {
        return within(section, ReplayLimits.MAX_SECTION_Y);
    }

    static boolean isBlockXzInWorld(int block) {
        return isSectionXzInWorld(ReplayLimits.sectionOf(block));
    }

    static boolean isBlockYInWorld(int block) {
        return isSectionYInWorld(ReplayLimits.sectionOf(block));
    }

    public static long sectionBytes(int largestState, int skyLightBytes, int blockLightBytes, int biomeCells) {
        return statesBytes(largestState) + skyLightBytes + blockLightBytes + (long) biomeCells * Integer.BYTES;
    }

    private static boolean within(int value, int bound) {
        return value >= -bound && value <= bound;
    }

    private static long statesBytes(int largestState) {
        if (largestState == 0) return 0;
        int bytesPerState = Integer.compareUnsigned(largestState, ReplayLimits.MAX_COMPACT_STATE) > 0 ? Integer.BYTES : Short.BYTES;
        return (long) ReplayLimits.SECTION_STATES * bytesPerState;
    }
}
