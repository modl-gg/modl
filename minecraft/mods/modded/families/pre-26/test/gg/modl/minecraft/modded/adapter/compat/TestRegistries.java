package gg.modl.minecraft.modded.adapter.compat;

import gg.modl.minecraft.modded.adapter.GameBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;

final class TestRegistries {
    private TestRegistries() {
    }

    static RegistryAccess bootstrapped() {
        GameBootstrap.run();
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }
}
