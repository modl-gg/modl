package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.features.FeaturePlayer;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;

import java.util.UUID;

@RequiredArgsConstructor
public class SpigotFeaturePlayer implements FeaturePlayer {
    private final Player player;

    @Override
    public UUID getUniqueId() {
        return player.getUniqueId();
    }

    @Override
    public String getName() {
        return player.getName();
    }
}
