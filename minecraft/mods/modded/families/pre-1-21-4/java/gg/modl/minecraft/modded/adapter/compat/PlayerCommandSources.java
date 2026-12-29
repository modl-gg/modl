package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.commands.CommandSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

public final class PlayerCommandSources {
    private PlayerCommandSources() {
    }

    public static CommandSource of(ServerPlayer player) {
        return player;
    }

    public static @Nullable ServerPlayer playerOf(CommandSource source, @Nullable MinecraftServer server) {
        return source instanceof ServerPlayer player ? player : null;
    }
}
