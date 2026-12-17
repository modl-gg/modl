package gg.modl.minecraft.modded;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;

public final class ModdedRuntimeLibraries {
    private ModdedRuntimeLibraries() {
    }

    public static RuntimeLibraryLoader bundled(PlatformType platform, PluginLogger logger, Path dataFolder, ClassLoader modClassLoader) {
        return load(platform, logger, dataFolder, library -> {
            throw new IllegalStateException("modl's " + platform + " mod bundles its libraries and cannot add " + library + " to the class path");
        }, modClassLoader);
    }

    public static RuntimeLibraryLoader load(PlatformType platform, PluginLogger logger, Path dataFolder, ModdedLibraryManager.ClassPath classPath,
                                            ClassLoader modClassLoader) {
        RuntimeLibraryLoader libraries = new RuntimeLibraryLoader(new ModdedLibraryManager(logger, dataFolder, classPath), platform,
                modClassLoader);
        libraries.loadAll();
        return libraries;
    }
}
