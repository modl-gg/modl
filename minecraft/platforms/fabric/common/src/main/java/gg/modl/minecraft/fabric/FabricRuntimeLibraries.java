package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;

public final class FabricRuntimeLibraries {
    private FabricRuntimeLibraries() {
    }

    public static RuntimeLibraryLoader load(PluginLogger logger, Path dataFolder) {
        RuntimeLibraryLoader libraries = new RuntimeLibraryLoader(FabricLibraryManager.create(logger, dataFolder), PlatformType.FABRIC,
                FabricRuntimeLibraries.class.getClassLoader());
        libraries.loadAll();
        return libraries;
    }
}
