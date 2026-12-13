package gg.modl.minecraft.fabric.compat;

import com.mojang.serialization.Dynamic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;

import java.io.IOException;

public final class ItemUpgrades {
    private ItemUpgrades() {
    }

    public static int currentDataVersion() {
        return GameDataVersion.current();
    }

    static CompoundTag toCurrent(CompoundTag saved, int savedDataVersion) throws IOException {
        int current = currentDataVersion();
        if (savedDataVersion == current) return saved;
        if (savedDataVersion > current) {
            throw new IOException("The items were saved by a newer Minecraft version (data version " + savedDataVersion + ")");
        }
        Tag upgraded = DataFixers.getDataFixer()
                .update(References.ITEM_STACK, new Dynamic<Tag>(NbtOps.INSTANCE, saved), savedDataVersion, current)
                .getValue();
        if (!(upgraded instanceof CompoundTag compound)) throw new IOException("An upgraded item is not a compound tag");
        return compound;
    }
}
