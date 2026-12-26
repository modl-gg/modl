package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.projectiles.ProjectileSource;
import org.jspecify.annotations.Nullable;

final class DamagingPlayer {
    private DamagingPlayer() {
    }

    static @Nullable Player of(@Nullable Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (!(damager instanceof Projectile)) return null;
        ProjectileSource shooter = ((Projectile) damager).getShooter();
        return shooter instanceof Player ? (Player) shooter : null;
    }
}
