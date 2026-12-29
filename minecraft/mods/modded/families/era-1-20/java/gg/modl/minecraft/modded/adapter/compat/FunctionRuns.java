package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.server.MinecraftServer;

public final class FunctionRuns {
    private FunctionRuns() {
    }

    public static boolean running(MinecraftServer server) {
        return server.getFunctions() instanceof FunctionRunState functions && functions.modl$runningFunction();
    }
}
