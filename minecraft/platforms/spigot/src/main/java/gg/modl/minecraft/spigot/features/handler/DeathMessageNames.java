package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.util.PublicMethods;
import gg.modl.minecraft.features.staffmode.NameMention;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

final class DeathMessageNames {
    private static final Optional<Method> MESSAGE_COMPONENT =
            PublicMethods.withoutParameters(PlayerDeathEvent.class, "deathMessage").stream().findFirst();

    private DeathMessageNames() {
    }

    static Predicate<String> of(PlayerDeathEvent event) {
        Set<String> named = MESSAGE_COMPONENT.map(message -> namedBy(message, event)).orElse(Collections.emptySet());
        if (!named.isEmpty()) return named::contains;
        String monster = monsterBehind(event.getEntity().getLastDamageCause());
        return NameMention.in(event.getDeathMessage()).and(name -> !name.equals(monster));
    }

    private static Set<String> namedBy(Method messageComponent, PlayerDeathEvent event) {
        try {
            return ComponentInsertions.of(messageComponent.invoke(event));
        } catch (ReflectiveOperationException | LinkageError unreadable) {
            return Collections.emptySet();
        }
    }

    private static @Nullable String monsterBehind(@Nullable EntityDamageEvent lastDamage) {
        if (!(lastDamage instanceof EntityDamageByEntityEvent)) return null;
        Entity damager = ((EntityDamageByEntityEvent) lastDamage).getDamager();
        ProjectileSource shooter = damager instanceof Projectile ? ((Projectile) damager).getShooter() : null;
        Entity attacker = shooter instanceof Entity ? (Entity) shooter : damager;
        return DamagingPlayer.of(attacker) == null ? attacker.getName() : null;
    }
}
