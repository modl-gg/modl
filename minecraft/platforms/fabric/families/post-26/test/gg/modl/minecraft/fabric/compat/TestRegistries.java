package gg.modl.minecraft.fabric.compat;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

final class TestRegistries {
    private TestRegistries() {
    }

    static RegistryAccess bootstrapped() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(vanillaLookup()).forEach(DataComponentInitializers.PendingComponents::apply);
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static HolderLookup.Provider vanillaLookup() throws ReflectiveOperationException {
        for (Method method : VanillaRegistries.class.getMethods()) {
            if (Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == 0
                    && method.getReturnType() == HolderLookup.Provider.class) {
                return (HolderLookup.Provider) method.invoke(null);
            }
        }
        throw new NoSuchMethodException("VanillaRegistries offers no lookup of the vanilla registries");
    }
}
