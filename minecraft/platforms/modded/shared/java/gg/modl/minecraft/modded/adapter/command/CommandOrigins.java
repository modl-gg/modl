package gg.modl.minecraft.modded.adapter.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.modded.adapter.command.CommandSourceFacts.Executor;
import gg.modl.minecraft.modded.adapter.command.CommandSourceFacts.Source;
import gg.modl.minecraft.modded.adapter.compat.CommandBlockSources;
import gg.modl.minecraft.modded.adapter.compat.PlayerCommandSources;
import gg.modl.minecraft.modded.adapter.mixin.CommandSourceStackAccess;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.rcon.RconConsoleSource;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

public final class CommandOrigins {
    private CommandOrigins() {
    }

    public static CommandOrigin of(CommandSourceStack stack) {
        return CommandOriginClassifier.classify(factsOf(stack));
    }

    private static CommandSourceFacts factsOf(CommandSourceStack stack) {
        CommandSource source = ((CommandSourceStackAccess) stack).modl$source();
        @Nullable Entity executor = stack.getEntity();
        if (executor instanceof ServerPlayer player && PlayerCommandSources.of(player) == source) {
            return new CommandSourceFacts(Source.PLAYER, player.getUUID(), Executor.SOURCE, null);
        }
        Source declared = kindOf(source);
        @Nullable UUID sourcePlayer = declared == Source.UNKNOWN ? playerIdOf(source, stack.getServer()) : null;
        Source kind = sourcePlayer != null ? Source.PLAYER : declared;
        Executor executes = executorOf(executor, kind);
        @Nullable UUID executorPlayer = executes == Executor.PLAYER && executor != null ? executor.getUUID() : null;
        return new CommandSourceFacts(kind, sourcePlayer, executes, executorPlayer);
    }

    private static Source kindOf(CommandSource source) {
        if (source instanceof MinecraftServer server) return ServerDispatches.of(server);
        if (source instanceof RconConsoleSource) return Source.REMOTE_CONSOLE;
        if (CommandBlockSources.isCommandBlock(source)) return Source.COMMAND_BLOCK;
        return Source.UNKNOWN;
    }

    private static @Nullable UUID playerIdOf(CommandSource source, @Nullable MinecraftServer server) {
        @Nullable ServerPlayer player = PlayerCommandSources.playerOf(source, server);
        return player == null ? null : player.getUUID();
    }

    private static Executor executorOf(@Nullable Entity executor, Source source) {
        if (executor == null) return Executor.NONE;
        if (source == Source.COMMAND_BLOCK && CommandBlockSources.isCommandBlockMinecart(executor)) return Executor.SOURCE;
        return executor instanceof ServerPlayer ? Executor.PLAYER : Executor.ENTITY;
    }
}
