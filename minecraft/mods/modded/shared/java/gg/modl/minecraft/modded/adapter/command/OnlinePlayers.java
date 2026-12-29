package gg.modl.minecraft.modded.adapter.command;

import gg.modl.minecraft.core.command.ConnectedPlayers;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

final class OnlinePlayers {
    private OnlinePlayers() {
    }

    static @Nullable ServerPlayer connected(@Nullable Entity entity, @Nullable MinecraftServer server) {
        if (!(entity instanceof ServerPlayer player) || server == null) return null;
        ConnectedPlayers<ServerPlayer> online = server.getPlayerList()::getPlayer;
        return online.isConnected(player, player.getUUID()) ? player : null;
    }
}
