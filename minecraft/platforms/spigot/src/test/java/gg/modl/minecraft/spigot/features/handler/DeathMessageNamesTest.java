package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeathMessageNamesTest {
    private final Player victim = mock(Player.class);
    private final PlayerDeathEvent death = mock(PlayerDeathEvent.class);

    @Test
    void aColouredNameIsFound() {
        died("§cObserver was doomed to fall by §6Staffer");

        assertTrue(DeathMessageNames.of(death).test("Staffer"));
        assertFalse(DeathMessageNames.of(death).test("Staff"));
    }

    @Test
    void theMonsterThatKilledIsNotAPlayerOfTheSameName() {
        died("Observer was slain by Zombie");
        assertTrue(DeathMessageNames.of(death).test("Zombie"));

        killedBy(mock(Zombie.class), "Zombie");
        assertFalse(DeathMessageNames.of(death).test("Zombie"));
    }

    @Test
    void theShooterOfAnArrowIsTheMonster() {
        died("Observer was shot by Skeleton");
        Skeleton skeleton = mock(Skeleton.class);
        when(skeleton.getName()).thenReturn("Skeleton");
        Arrow arrow = mock(Arrow.class);
        when(arrow.getShooter()).thenReturn(skeleton);
        killedBy(arrow, "Arrow");

        assertFalse(DeathMessageNames.of(death).test("Skeleton"));
    }

    private void died(String message) {
        when(death.getEntity()).thenReturn(victim);
        when(death.getDeathMessage()).thenReturn(message);
    }

    private void killedBy(Entity damager, String name) {
        when(damager.getName()).thenReturn(name);
        EntityDamageByEntityEvent damage = mock(EntityDamageByEntityEvent.class);
        when(damage.getDamager()).thenReturn(damager);
        when(victim.getLastDamageCause()).thenReturn(damage);
    }
}
