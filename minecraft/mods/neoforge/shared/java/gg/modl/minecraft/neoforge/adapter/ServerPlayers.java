package gg.modl.minecraft.neoforge.adapter;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.function.Consumer;

public final class ServerPlayers {
    private ServerPlayers() {
    }

    public static void ifServerPlayer(Entity entity, Consumer<ServerPlayer> action) {
        if (entity instanceof ServerPlayer player) action.accept(player);
    }
}
