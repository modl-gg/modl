package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.text.ChatText;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jspecify.annotations.Nullable;

final class SilentContainer implements InventoryHolder {
    private static final int ROW_SLOTS = 9;
    private static final int MAX_ROWS = 6;

    private final Inventory inventory;

    private SilentContainer(int size, String title) {
        this.inventory = Bukkit.createInventory(this, chestSizeFor(size), title);
    }

    static int chestSizeFor(int slots) {
        int rows = (slots + ROW_SLOTS - 1) / ROW_SLOTS;
        return Math.max(1, Math.min(MAX_ROWS, rows)) * ROW_SLOTS;
    }

    static Inventory create(int size, ChatText title) {
        return new SilentContainer(size, title.legacyText()).inventory;
    }

    static boolean isSilent(@Nullable Inventory inventory) {
        return inventory != null && inventory.getHolder() instanceof SilentContainer;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
