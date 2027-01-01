package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class DeathInvolvement {
    private DeathInvolvement() {
    }

    static Set<UUID> killersOf(Player victim) {
        Set<UUID> killers = new HashSet<>();
        Player killer = victim.getKiller();
        if (killer != null) killers.add(killer.getUniqueId());
        EntityDamageEvent lastDamage = victim.getLastDamageCause();
        if (lastDamage instanceof EntityDamageByEntityEvent) {
            UUID behind = playerBehind(((EntityDamageByEntityEvent) lastDamage).getDamager());
            if (behind != null) killers.add(behind);
        }
        return killers;
    }

    private static @Nullable UUID playerBehind(Entity damager) {
        if (damager instanceof Tameable) {
            Tameable pet = (Tameable) damager;
            return pet.getOwner() == null ? null : pet.getOwner().getUniqueId();
        }
        Player player = DamagingPlayer.of(damager instanceof TNTPrimed ? ((TNTPrimed) damager).getSource() : damager);
        return player == null ? null : player.getUniqueId();
    }
}
