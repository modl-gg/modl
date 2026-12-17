package gg.modl.minecraft.modded.adapter.command;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

final class OnlinePlayers {
    private OnlinePlayers() {
    }

    static @Nullable ServerPlayer connected(@Nullable Entity entity, @Nullable MinecraftServer server) {
        if (!(entity instanceof ServerPlayer player) || server == null) return null;
        return server.getPlayerList().getPlayer(player.getUUID()) == player ? player : null;
    }
}
