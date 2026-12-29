package gg.modl.minecraft.modded.adapter.command;

import gg.modl.minecraft.modded.adapter.command.CommandSourceFacts.Source;
import gg.modl.minecraft.modded.adapter.compat.FunctionRuns;
import net.minecraft.server.MinecraftServer;

final class ServerDispatches {
    private ServerDispatches() {
    }

    static Source of(MinecraftServer server) {
        if (!server.isSameThread()) return Source.SERVER_OTHER;
        return of(ConsoleLines.vanillaConsole().runningTypedLine(), FunctionRuns.running(server));
    }

    static Source of(boolean runningTypedLine, boolean runningFunction) {
        if (runningTypedLine) return Source.SERVER_CONSOLE_INPUT;
        return runningFunction ? Source.SERVER_FUNCTION : Source.SERVER_OTHER;
    }
}
