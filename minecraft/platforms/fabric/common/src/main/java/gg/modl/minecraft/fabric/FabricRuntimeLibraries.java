package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.ModdedRuntimeLibraries;
import net.fabricmc.loader.impl.launch.FabricLauncher;

import java.nio.file.Path;

public final class FabricRuntimeLibraries {
    private FabricRuntimeLibraries() {
    }

    public static RuntimeLibraryLoader load(PluginLogger logger, Path dataFolder) {
        FabricLauncher launcher = LoaderClassPath.require(FabricMods.versionOf(FabricModIds.LOADER));
        return ModdedRuntimeLibraries.load(PlatformType.FABRIC, logger, dataFolder, launcher::addToClassPath,
                FabricRuntimeLibraries.class.getClassLoader());
    }
}
