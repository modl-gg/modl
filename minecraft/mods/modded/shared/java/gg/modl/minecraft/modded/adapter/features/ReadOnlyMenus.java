package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.modded.adapter.compat.ReadOnlyChestMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.List;

final class ReadOnlyMenus {
    private static final int ROW_SIZE = 9;
    private static final int MAX_ROWS = 6;

    private ReadOnlyMenus() {
    }

    static void open(ServerPlayer viewer, Component title, List<ItemStack> items) {
        int rows = Math.max(1, Math.min(MAX_ROWS, (items.size() + ROW_SIZE - 1) / ROW_SIZE));
        SimpleContainer copy = new SimpleContainer(rows * ROW_SIZE);
        for (int slot = 0; slot < Math.min(items.size(), copy.getContainerSize()); slot++) {
            copy.setItem(slot, items.get(slot).copy());
        }
        viewer.openMenu(new SimpleMenuProvider((id, inventory, player) ->
                new ReadOnlyChestMenu(menuType(rows), id, inventory, copy, rows), title));
    }

    private static MenuType<ChestMenu> menuType(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }
}
