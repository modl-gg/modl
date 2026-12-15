package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.fabric.compat.CommandBlockSources;
import gg.modl.minecraft.fabric.compat.PlayerCommandSources;
import gg.modl.minecraft.fabric.mixin.CommandSourceStackAccess;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.rcon.RconConsoleSource;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

public final class CommandOrigins {
    private CommandOrigins() {
    }

    public static CommandOrigin of(CommandSourceStack stack) {
        CommandSource source = sourceOf(stack);
        @Nullable Entity executor = stack.getEntity();
        if (executor instanceof ServerPlayer player && PlayerCommandSources.of(player) == source) {
            return CommandOrigin.player(player.getUUID());
        }
        CommandOrigin issuer = issuerOf(stack, source);
        if (executor == null || ownEntity(issuer, executor)) return issuer;
        return CommandOrigin.executedAs(issuer, executor instanceof ServerPlayer target ? target.getUUID() : null);
    }

    private static CommandOrigin issuerOf(CommandSourceStack stack, CommandSource source) {
        if (source instanceof MinecraftServer) {
            return ((CommandSourceStackAccess) stack).modl$silent() ? CommandOrigin.function() : CommandOrigin.serverConsole();
        }
        if (source instanceof RconConsoleSource) return CommandOrigin.remoteConsole();
        if (CommandBlockSources.isCommandBlock(source)) return CommandOrigin.commandBlock();
        @Nullable ServerPlayer player = PlayerCommandSources.playerOf(source, stack.getServer());
        return player != null ? CommandOrigin.player(player.getUUID()) : CommandOrigin.unrecognized();
    }

    private static boolean ownEntity(CommandOrigin issuer, Entity executor) {
        return issuer.kind() == CommandOrigin.Kind.COMMAND_BLOCK && CommandBlockSources.isCommandBlockMinecart(executor);
    }

    private static CommandSource sourceOf(CommandSourceStack source) {
        return ((CommandSourceStackAccess) source).modl$source();
    }
}
