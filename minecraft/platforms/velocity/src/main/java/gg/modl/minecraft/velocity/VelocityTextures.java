package gg.modl.minecraft.velocity;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.util.GameProfile;
import org.jspecify.annotations.Nullable;

final class VelocityTextures {
    private VelocityTextures() {
    }

    static @Nullable String of(Player player) {
        for (GameProfile.Property property : player.getGameProfileProperties()) {
            if ("textures".equals(property.getName())) return property.getValue();
        }
        return null;
    }
}
