package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.Material;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RestrictedPlayerGuardTest {
    private final UUID locked = UUID.randomUUID();
    private final RestrictedPlayerGuard guard = new RestrictedPlayerGuard(locked::equals);

    @BeforeEach
    void register() {
        RegisteredListeners.registerHandlers(guard);
    }

    @AfterEach
    void unregister() {
        HandlerList.unregisterAll(guard);
    }

    @Test
    void aLockedPlayerChangesNothingAroundThem() {
        for (Event event : actionsOf(player(locked))) assertDispatched(event, true);
    }

    @Test
    void aFreePlayerIsLeftAlone() {
        for (Event event : actionsOf(player(UUID.randomUUID()))) assertDispatched(event, false);
    }

    @Test
    void anArrowOfALockedPlayerBreaksNothing() {
        Arrow arrow = mock(Arrow.class);
        Player shooter = player(locked);
        when(arrow.getShooter()).thenReturn(shooter);

        for (Event event : attacksBy(arrow)) assertDispatched(event, true);
    }

    @Test
    void aVehicleDamagedWithoutAnAttackerIsIgnored() {
        VehicleDamageEvent event = new VehicleDamageEvent(mock(Boat.class), null, 1.0);

        RegisteredListeners.dispatch(event);

        assertFalse(event.isCancelled());
    }

    private static List<Event> actionsOf(Player player) {
        InventoryView view = mock(InventoryView.class);
        when(view.getPlayer()).thenReturn(player);
        ItemStack stack = new ItemStack(Material.DIAMOND);
        ArmorStand stand = mock(ArmorStand.class);
        List<Event> actions = new ArrayList<>(attacksBy(player));
        actions.add(new PlayerInteractAtEntityEvent(player, stand, new Vector()));
        actions.add(new PlayerArmorStandManipulateEvent(player, stand, stack, stack, EquipmentSlot.HAND));
        actions.add(new InventoryDragEvent(view, null, stack, false, Collections.singletonMap(0, stack)));
        return actions;
    }

    private static List<Event> attacksBy(Entity attacker) {
        return Arrays.asList(
                new VehicleDamageEvent(mock(Boat.class), attacker, 1.0),
                new VehicleDestroyEvent(mock(Boat.class), attacker),
                new HangingBreakByEntityEvent(mock(Painting.class), attacker));
    }

    private static void assertDispatched(Event event, boolean cancelled) {
        RegisteredListeners.dispatch(event);
        assertEquals(cancelled, ((Cancellable) event).isCancelled(), event.getEventName());
    }

    private static Player player(UUID uuid) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        return player;
    }
}
