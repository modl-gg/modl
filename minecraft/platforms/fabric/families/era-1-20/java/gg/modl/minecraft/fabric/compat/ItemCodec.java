package gg.modl.minecraft.fabric.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;

public final class ItemCodec {
    private ItemCodec() {
    }

    public static String encode(ItemStack item, MinecraftServer server) throws IOException {
        return NbtText.write(item.save(new CompoundTag()));
    }

    public static ItemStack decode(String text, int savedDataVersion, MinecraftServer server) throws IOException {
        return ItemStack.of(ItemUpgrades.toCurrent(NbtText.read(text), savedDataVersion));
    }
}
