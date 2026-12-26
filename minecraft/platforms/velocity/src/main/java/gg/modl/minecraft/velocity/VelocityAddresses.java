package gg.modl.minecraft.velocity;

import com.velocitypowered.api.proxy.Player;

final class VelocityAddresses {
    private VelocityAddresses() {
    }

    static String of(Player player) {
        return player.getRemoteAddress().getAddress().getHostAddress();
    }
}
