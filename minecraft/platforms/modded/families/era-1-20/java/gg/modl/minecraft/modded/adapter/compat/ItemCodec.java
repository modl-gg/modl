package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;

public final class ItemCodec {
    private ItemCodec() {
    }

    public static String encode(ItemStack item, RegistryAccess registries) throws IOException {
        return NbtText.write(item.save(new CompoundTag()));
    }

    public static ItemStack decode(String text, int savedDataVersion, RegistryAccess registries) throws IOException {
        ItemStack item = ItemStack.of(ItemUpgrades.toCurrent(NbtText.read(text), savedDataVersion));
        if (item.isEmpty()) throw new IOException("A saved item is unknown on this server or cannot be read");
        return item;
    }
}
