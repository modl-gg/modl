package gg.modl.minecraft.fabric.compat;

import net.minecraft.commands.CommandSource;
import net.minecraft.server.level.ServerPlayer;

public final class PlayerCommandSources {
    private PlayerCommandSources() {
    }

    public static CommandSource of(ServerPlayer player) {
        return player.commandSource();
    }
}
