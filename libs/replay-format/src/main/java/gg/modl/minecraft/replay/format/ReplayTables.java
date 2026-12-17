package gg.modl.minecraft.replay.format;

public final class ReplayTables {
    private int strings;
    private int blockStates;

    public void addStrings(int count) throws ReplayFormatException {
        strings = grown(strings, count, ReplayLimits.MAX_STRINGS, "too many strings");
    }

    public void addBlockStates(int count) throws ReplayFormatException {
        blockStates = grown(blockStates, count, ReplayLimits.MAX_BLOCK_STATES, "too many block states");
    }

    public boolean isPaletteEmpty() {
        return blockStates == 0;
    }

    public void requireLeadingAir(String firstBlockStateName) throws ReplayFormatException {
        if (!ReplayFileFormat.isAir(firstBlockStateName)) throw new ReplayFormatException("the block palette does not start with air");
    }

    public void requireString(int index) throws ReplayFormatException {
        requireRead(index, strings, "string index out of range");
    }

    public void requireBlockState(int index) throws ReplayFormatException {
        requireRead(index, blockStates, "block state out of range");
    }

    private static int grown(int size, int added, int limit, String problem) throws ReplayFormatException {
        long grown = (long) size + added;
        if (grown > limit) throw new ReplayFormatException(problem);
        return (int) grown;
    }

    private static void requireRead(int index, int entriesRead, String problem) throws ReplayFormatException {
        if (Integer.toUnsignedLong(index) >= entriesRead) throw new ReplayFormatException(problem);
    }
}
