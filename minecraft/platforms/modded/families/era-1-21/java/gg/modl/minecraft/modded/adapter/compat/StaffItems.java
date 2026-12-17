package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.function.Consumer;

public final class StaffItems {
    private StaffItems() {
    }

    public static ItemStack create(String itemId, Component name, List<Component> lore, Consumer<String> warnings) {
        ItemStack item = new ItemStack(Ids.item(itemId).orElseGet(() -> {
            warnings.accept("Unknown item " + itemId + "; using paper");
            return Items.PAPER;
        }));
        item.set(DataComponents.CUSTOM_NAME, name);
        if (!lore.isEmpty()) item.set(DataComponents.LORE, new ItemLore(lore));
        return item;
    }
}
