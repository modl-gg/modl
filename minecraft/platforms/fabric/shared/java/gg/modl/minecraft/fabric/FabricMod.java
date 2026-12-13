package gg.modl.minecraft.fabric;

import net.fabricmc.api.DedicatedServerModInitializer;

public final class FabricMod implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        new FabricModl().initialize();
    }
}
