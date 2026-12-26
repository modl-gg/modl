package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Entity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

final class RestrictedPlayerGuard implements Listener {
    private final Predicate<UUID> locked;

    RestrictedPlayerGuard(Predicate<UUID> locked) {
        this.locked = locked;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        cancelIfLocked(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        cancelIfLocked(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent event) {
        cancelIfLocked(DamagingPlayer.of(event.getAttacker()), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        cancelIfLocked(DamagingPlayer.of(event.getAttacker()), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        cancelIfLocked(DamagingPlayer.of(event.getRemover()), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        cancelIfLocked(event.getWhoClicked(), event);
    }

    private void cancelIfLocked(@Nullable Entity player, Cancellable event) {
        if (player != null && locked.test(player.getUniqueId())) event.setCancelled(true);
    }
}
