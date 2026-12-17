package gg.modl.minecraft.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(NeoForgeModIds.MODL)
public final class NeoForgeMod {
    public NeoForgeMod(IEventBus modBus) {
        adapter(MinecraftRelease.version()).initialize(modBus);
    }

    private static NeoForgeAdapter adapter(String minecraft) {
        String adapterClass = NeoForgeAdapters.adapterClass(minecraft);
        if (adapterClass == null) {
            throw new IllegalStateException("modl supports Minecraft " + NeoForgeAdapters.SUPPORTED + " on NeoForge, not " + minecraft);
        }
        try {
            return Class.forName(adapterClass, true, NeoForgeMod.class.getClassLoader()).asSubclass(NeoForgeAdapter.class)
                    .getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("modl cannot load its Minecraft " + minecraft + " adapter " + adapterClass, failure);
        }
    }
}
