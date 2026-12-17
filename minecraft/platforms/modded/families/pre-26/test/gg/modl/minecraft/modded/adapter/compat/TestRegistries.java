package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;

final class TestRegistries {
    private TestRegistries() {
    }

    static RegistryAccess bootstrapped() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }
}
