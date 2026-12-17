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
            requireInWorld(ReplayWorld.isSectionXzInWorld(value), SECTION_OUTSIDE);
        }
    },
    SECTION_Y {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            requireInWorld(ReplayWorld.isSectionYInWorld(value), SECTION_OUTSIDE);
        }
    },
    BLOCK_XZ {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            requireInWorld(ReplayWorld.isBlockXzInWorld(value), BLOCK_OUTSIDE);
        }
    },
    BLOCK_Y {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            requireInWorld(ReplayWorld.isBlockYInWorld(value), BLOCK_OUTSIDE);
        }
    },
    DIMENSION_HEIGHT {
        @Override
        void require(int value, ReplayTables tables) throws ReplayFormatException {
            ReplayWorld.requireValidHeight(value);
        }
    };

    static final String SECTION_OUTSIDE = "section outside the world";
    static final String BLOCK_OUTSIDE = "block outside the world";

    abstract void require(int value, ReplayTables tables) throws ReplayFormatException;

    private static void requireInWorld(boolean inWorld, String problem) throws ReplayFormatException {
        if (!inWorld) throw new ReplayFormatException(problem);
    }
}
