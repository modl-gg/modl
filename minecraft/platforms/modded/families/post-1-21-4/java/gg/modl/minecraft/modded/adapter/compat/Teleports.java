package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collections;

public final class Teleports {
    private Teleports() {
    }

    public static boolean teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        return player.teleportTo(level, x, y, z, Collections.emptySet(), yaw, pitch, true);
    }
}
