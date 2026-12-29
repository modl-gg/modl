package gg.modl.minecraft.fabric;

import gg.modl.minecraft.modded.adapter.ModdedStart;

public final class ModlFabricAdapter implements FabricAdapter {
    @Override
    public void initialize() {
        ModdedStart.run(new FabricModdedLoader());
    }
}
