package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeathInvolvementTest {
    private final UUID staffUuid = UUID.randomUUID();
    private final Player staff = mock(Player.class);
    private final Player victim = mock(Player.class);

    @BeforeEach
    void nameTheStaffMember() {
        when(staff.getUniqueId()).thenReturn(staffUuid);
    }

    @Test
    void thePlayerCreditedWithTheKillIsInvolved() {
        when(victim.getKiller()).thenReturn(staff);

        assertEquals(Collections.singleton(staffUuid), DeathInvolvement.killersOf(victim));
    }

    @Test
    void theShooterOfAnArrowIsInvolved() {
        Arrow arrow = mock(Arrow.class);
        when(arrow.getShooter()).thenReturn(staff);

        assertKilledBy(arrow);
    }

    @Test
    void theOwnerOfAPetIsInvolved() {
        Wolf wolf = mock(Wolf.class);
        when(wolf.getOwner()).thenReturn(staff);

        assertKilledBy(wolf);
    }

    @Test
    void thePlayerWhoLitTheTntIsInvolved() {
        TNTPrimed tnt = mock(TNTPrimed.class);
        when(tnt.getSource()).thenReturn(staff);

        assertKilledBy(tnt);
    }

    @Test
    void monstersAndWildAnimalsInvolveNobody() {
        killedBy(mock(Zombie.class));
        assertEquals(Collections.emptySet(), DeathInvolvement.killersOf(victim));

        killedBy(mock(Wolf.class));
        assertEquals(Collections.emptySet(), DeathInvolvement.killersOf(victim));
    }

    private void assertKilledBy(Entity damager) {
        killedBy(damager);
        assertEquals(Collections.singleton(staffUuid), DeathInvolvement.killersOf(victim));
    }

    private void killedBy(Entity damager) {
        EntityDamageByEntityEvent damage = mock(EntityDamageByEntityEvent.class);
        when(damage.getDamager()).thenReturn(damager);
        when(victim.getLastDamageCause()).thenReturn(damage);
    }
}
