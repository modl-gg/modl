package gg.modl.minecraft.modded.adapter.compat;

import gg.modl.minecraft.modded.adapter.mixin.CommandsAccess;
import gg.modl.minecraft.modded.adapter.mixin.ExecutionContextAccess;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

public final class FunctionRuns {
    private static final int TOP_LEVEL_DEPTH = 0;

    private FunctionRuns() {
    }

    public static boolean running(MinecraftServer server) {
        @Nullable ExecutionContext<CommandSourceStack> running = CommandsAccess.modl$currentExecution().get();
        return running != null && ((ExecutionContextAccess) running).modl$currentFrameDepth() > TOP_LEVEL_DEPTH;
    }
}
