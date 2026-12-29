package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.function.Consumer;

public final class StaffItems {
    private static final String DISPLAY = "display";
    private static final String LORE = "Lore";

    private StaffItems() {
    }

    public static ItemStack create(String itemId, Component name, List<Component> lore, Consumer<String> warnings) {
        ItemStack item = new ItemStack(Ids.item(itemId).orElseGet(() -> {
            warnings.accept("Unknown item " + itemId + "; using paper");
            return Items.PAPER;
        }));
        item.setHoverName(name);
        if (!lore.isEmpty()) {
            ListTag lines = new ListTag();
            for (Component line : lore) lines.add(StringTag.valueOf(Component.Serializer.toJson(line)));
            CompoundTag display = item.getOrCreateTagElement(DISPLAY);
            display.put(LORE, lines);
        }
        return item;
    }
}
