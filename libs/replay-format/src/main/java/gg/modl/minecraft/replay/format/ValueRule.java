package gg.modl.minecraft.replay.format;

enum ValueRule {
    NONE {
        @Override
        void require(int value, ReplayTables tables) {
        }
    },
    STRING {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            tables.requireString(value);
        }
    },
    BLOCK_STATE {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            tables.requireBlockState(value);
        }
    },
    SECTION_XZ {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            within(value, ReplayLimits.MAX_SECTION_XZ, SECTION_OUTSIDE);
        }
    },
    SECTION_Y {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            within(value, ReplayLimits.MAX_SECTION_Y, SECTION_OUTSIDE);
        }
    },
    BLOCK_XZ {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            within(ReplayLimits.sectionOf(value), ReplayLimits.MAX_SECTION_XZ, BLOCK_OUTSIDE);
        }
    },
    BLOCK_Y {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            within(ReplayLimits.sectionOf(value), ReplayLimits.MAX_SECTION_Y, BLOCK_OUTSIDE);
        }
    },
    DIMENSION_HEIGHT {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            boolean whole = value != 0 && value % ReplayLimits.SECTION_BLOCKS_PER_AXIS == 0;
            if (!whole || Integer.compareUnsigned(value, ReplayLimits.MAX_DIMENSION_HEIGHT) > 0) {
                throw new ReplayFormatException("invalid dimension height");
            }
        }
    };

    private static final String SECTION_OUTSIDE = "section outside the world";
    private static final String BLOCK_OUTSIDE = "block outside the world";

    abstract void require(int value, ReplayTables tables) throws ReplayFormatException;

    private static void within(int value, int bound, String problem) throws ReplayFormatException {
        if (value < -bound || value > bound) throw new ReplayFormatException(problem);
    }
}
