package gg.modl.minecraft.fabric.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;

public final class ItemCodec {
    private ItemCodec() {
    }

    public static String encode(ItemStack item, MinecraftServer server) throws IOException {
        Tag tag = ItemStack.OPTIONAL_CODEC.encodeStart(ops(server), item).getOrThrow();
        if (!(tag instanceof CompoundTag compound)) throw new IOException("An item did not save as a compound tag");
        return NbtText.write(compound);
    }

    public static ItemStack decode(String text, int savedDataVersion, MinecraftServer server) throws IOException {
        return ItemStack.OPTIONAL_CODEC.parse(ops(server), ItemUpgrades.toCurrent(NbtText.read(text), savedDataVersion)).getOrThrow();
    }

    private static RegistryOps<Tag> ops(MinecraftServer server) {
        return server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
    }
}
