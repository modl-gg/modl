package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.util.PluginLogger;

public enum ConsoleInputNotice {
    PROXY("modl cannot recognize commands typed in this server's console, so console-only commands such as /modl import "
            + "are refused until modl is updated."),
    SERVER("modl cannot recognize commands typed in this server's console, so console-only commands such as /modl import, "
            + "and /modlserver reload from the console, are refused until modl is updated."),
    SERVER_BEHIND_PROXY("modl cannot recognize commands typed in this server's console, so /modlserver reload from the "
            + "console is refused until modl is updated.");

    private final String message;

    ConsoleInputNotice(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }

    public void announce(PluginLogger logger) {
        logger.warning(message);
    }
}
