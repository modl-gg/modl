package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

final class InventorySnapshot {
    private static final int STORAGE_SLOTS = 36;

    private InventorySnapshot() {
    }

    static @Nullable ItemStack[] of(@Nullable ItemStack[] contents, @Nullable ItemStack[] armor) {
        boolean armorIsApart = contents.length == STORAGE_SLOTS;
        @Nullable ItemStack[] snapshot = new ItemStack[contents.length + (armorIsApart ? armor.length : 0)];
        copyInto(snapshot, 0, contents);
        if (armorIsApart) copyInto(snapshot, STORAGE_SLOTS, armor);
        return snapshot;
    }

    private static void copyInto(@Nullable ItemStack[] snapshot, int firstSlot, @Nullable ItemStack[] items) {
        for (int i = 0; i < items.length; i++) {
            ItemStack item = items[i];
            snapshot[firstSlot + i] = item == null ? null : item.clone();
        }
    }
}
