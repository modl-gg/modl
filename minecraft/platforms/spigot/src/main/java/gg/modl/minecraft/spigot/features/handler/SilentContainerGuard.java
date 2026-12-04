package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

final class SilentContainerGuard implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        keepReadOnly(event.getView().getTopInventory(), event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        keepReadOnly(event.getView().getTopInventory(), event);
    }

    private static void keepReadOnly(Inventory topInventory, Cancellable event) {
        if (SilentContainer.isSilent(topInventory)) event.setCancelled(true);
    }
}
