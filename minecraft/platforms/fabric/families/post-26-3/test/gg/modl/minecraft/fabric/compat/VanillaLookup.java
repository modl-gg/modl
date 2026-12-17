package gg.modl.minecraft.fabric.compat;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.registries.VanillaRegistries;

final class VanillaLookup {
    private VanillaLookup() {
    }

    static HolderLookup.Provider create() {
        return VanillaRegistries.createWorldLookup();
    }
}
