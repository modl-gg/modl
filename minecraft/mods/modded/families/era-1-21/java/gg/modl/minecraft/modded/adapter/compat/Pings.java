package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.server.level.ServerPlayer;

public final class Pings {
    private Pings() {
    }

    public static int of(ServerPlayer player) {
        return player.connection.latency();
    }
}
