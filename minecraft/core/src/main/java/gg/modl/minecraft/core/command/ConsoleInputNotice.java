package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.util.PluginLogger;

public final class ConsoleInputNotice {
    public static final String MESSAGE = "modl cannot recognize commands typed in this server's console, so console-only "
            + "commands such as /modl import are refused until modl is updated.";

    private ConsoleInputNotice() {
    }

    public static void announce(PluginLogger logger) {
        logger.warning(MESSAGE);
    }
}
