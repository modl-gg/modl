package gg.modl.minecraft.spigot.features;

import com.github.retrooper.packetevents.protocol.item.ItemStack;
import gg.modl.minecraft.features.FeatureScheduler;
import lombok.Value;
import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.PlayerInventory;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

final class InventoryReads implements Listener {
    private static final long NEXT_TICK = 1L;
    private static final int ARMOR_SLOTS = 4;
    private static final int BOOTS_MENU_SLOT = 8;

    private final FeatureScheduler scheduler;
    private final Predicate<UUID> recorded;
    private final Function<org.bukkit.inventory.ItemStack, ItemStack> converter;
    private final BiConsumer<UUID, Map<Integer, ItemStack>> recorder;
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Map<Integer, ConvertedItem>> lastReads = new ConcurrentHashMap<>();

    InventoryReads(FeatureScheduler scheduler, Predicate<UUID> recorded,
                   Function<org.bukkit.inventory.ItemStack, ItemStack> converter,
                   BiConsumer<UUID, Map<Integer, ItemStack>> recorder) {
        this.scheduler = scheduler;
        this.recorded = recorded;
        this.converter = converter;
        this.recorder = recorder;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        readNextTick(event.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        readNextTick(event.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        readNextTick(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        readNextTick(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        pending.remove(player);
        lastReads.remove(player);
    }

    void clear() {
        pending.clear();
        lastReads.clear();
    }

    Map<Integer, ItemStack> menuSlots(UUID player, PlayerInventory inventory) {
        Map<Integer, ConvertedItem> before = lastReads.getOrDefault(player, Collections.<Integer, ConvertedItem>emptyMap());
        Map<Integer, ConvertedItem> current = new HashMap<>();
        org.bukkit.inventory.ItemStack[] contents = inventory.getContents();
        for (int i = 0; i < contents.length; i++) put(current, before, toMenuSlot(i), contents[i]);
        org.bukkit.inventory.ItemStack[] armor = inventory.getArmorContents();
        for (int i = 0; i < armor.length && i < ARMOR_SLOTS; i++) put(current, before, BOOTS_MENU_SLOT - i, armor[i]);
        lastReads.put(player, current);
        Map<Integer, ItemStack> slots = new HashMap<>();
        current.forEach((slot, item) -> slots.put(slot, item.getConverted()));
        return slots;
    }

    private void readNextTick(HumanEntity player) {
        UUID uuid = player.getUniqueId();
        if (!recorded.test(uuid) || !pending.add(uuid)) return;
        scheduler.runForPlayerLater(uuid, () -> {
            if (!pending.remove(uuid) || !recorded.test(uuid)) return;
            recorder.accept(uuid, menuSlots(uuid, player.getInventory()));
        }, NEXT_TICK);
    }

    private void put(Map<Integer, ConvertedItem> current, Map<Integer, ConvertedItem> before, int slot,
                     org.bukkit.inventory.@Nullable ItemStack item) {
        if (slot < 0 || item == null || item.getType() == Material.AIR) return;
        ConvertedItem known = before.get(slot);
        current.put(slot, known != null && known.getOriginal().equals(item) ? known
                : new ConvertedItem(item.clone(), converter.apply(item)));
    }

    static int toMenuSlot(int bukkitSlot) {
        if (bukkitSlot >= 0 && bukkitSlot <= 8) return 36 + bukkitSlot;
        if (bukkitSlot <= 35) return bukkitSlot;
        switch (bukkitSlot) {
            case 36: return 8;
            case 37: return 7;
            case 38: return 6;
            case 39: return 5;
            case 40: return 45;
            default: return -1;
        }
    }

    @Value
    private static class ConvertedItem {
        org.bukkit.inventory.ItemStack original;
        ItemStack converted;
    }
}
