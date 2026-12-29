package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

public final class ReadOnlyChestMenu extends ChestMenu {
    public ReadOnlyChestMenu(MenuType<?> type, int id, Inventory viewer, Container shown, int rows) {
        super(type, id, viewer, shown, rows);
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }
}
