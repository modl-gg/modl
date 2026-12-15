package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.fabric.compat.PlayerCommandSources;
import gg.modl.minecraft.fabric.mixin.CommandSourceStackAccess;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.rcon.RconConsoleSource;
import org.jspecify.annotations.Nullable;

public final class CommandOrigins {
    private CommandOrigins() {
    }

    public static boolean isServerConsole(CommandSourceStack source) {
        return originOf(source) instanceof MinecraftServer;
    }

    public static boolean isRemoteConsole(CommandSourceStack source) {
        return originOf(source) instanceof RconConsoleSource;
    }

    public static boolean isAnyConsole(CommandSourceStack source) {
        return isServerConsole(source) || isRemoteConsole(source);
    }

    public static boolean isRecognized(CommandSourceStack source) {
        return isAnyConsole(source) || playerOf(source) != null;
    }

    public static @Nullable ServerPlayer playerOf(CommandSourceStack source) {
        @Nullable ServerPlayer player = source.getPlayer();
        return player != null && PlayerCommandSources.of(player) == originOf(source) ? player : null;
    }

    private static CommandSource originOf(CommandSourceStack source) {
        return ((CommandSourceStackAccess) source).modl$source();
    }
}
