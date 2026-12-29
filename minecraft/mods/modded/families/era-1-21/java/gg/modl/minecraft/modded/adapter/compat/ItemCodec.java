package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;

public final class ItemCodec {
    private ItemCodec() {
    }

    public static String encode(ItemStack item, RegistryAccess registries) throws IOException {
        Tag tag = ItemStack.OPTIONAL_CODEC.encodeStart(ops(registries), item).getOrThrow();
        if (!(tag instanceof CompoundTag compound)) throw new IOException("An item did not save as a compound tag");
        return NbtText.write(compound);
    }

    public static ItemStack decode(String text, int savedDataVersion, RegistryAccess registries) throws IOException {
        return ItemStack.OPTIONAL_CODEC.parse(ops(registries), ItemUpgrades.toCurrent(NbtText.read(text), savedDataVersion)).getOrThrow();
    }

    private static RegistryOps<Tag> ops(RegistryAccess registries) {
        return registries.createSerializationContext(NbtOps.INSTANCE);
    }
}
