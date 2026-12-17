package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.fabric.compat.FunctionRuns;
import net.minecraft.server.MinecraftServer;

final class ServerDispatches {
    private ServerDispatches() {
    }

    static ConsoleDispatch of(MinecraftServer server) {
        if (!server.isSameThread()) return ConsoleDispatch.OTHER;
        if (FunctionRuns.running(server)) return ConsoleDispatch.FUNCTION;
        if (server instanceof ConsoleInputRuns runs && runs.modl$runningConsoleInput()) return ConsoleDispatch.CONSOLE_INPUT;
        return ConsoleDispatch.OTHER;
    }
}
