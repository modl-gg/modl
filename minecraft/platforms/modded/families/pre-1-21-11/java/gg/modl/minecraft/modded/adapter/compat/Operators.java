package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.commands.CommandSourceStack;

public final class Operators {
    private static final int GAMEMASTER_LEVEL = 2;

    private Operators() {
    }

    public static boolean isOperator(CommandSourceStack source) {
        return source.hasPermission(GAMEMASTER_LEVEL);
    }
}
