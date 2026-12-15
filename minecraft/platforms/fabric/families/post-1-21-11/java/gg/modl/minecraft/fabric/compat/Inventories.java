package gg.modl.minecraft.fabric.compat;

import net.minecraft.world.entity.player.Inventory;

public final class Inventories {
    private Inventories() {
    }

    public static int selectedSlot(Inventory inventory) {
        return inventory.getSelectedSlot();
    }
}
