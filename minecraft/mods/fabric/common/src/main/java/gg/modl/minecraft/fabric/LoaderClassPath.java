package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.boot.UnmetPrerequisiteException;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

import java.nio.file.Path;
import java.util.Optional;

final class LoaderClassPath {
    static final String ADD_TO_CLASS_PATH = "addToClassPath";

    private LoaderClassPath() {
    }

    static FabricLauncher require(String loaderVersion) {
        try {
            Optional<StartupFailure> unmet = unmetBy(FabricLauncher.class, loaderVersion);
            if (unmet.isPresent()) throw new UnmetPrerequisiteException(unmet.get());
            return FabricLauncherBase.getLauncher();
        } catch (LinkageError missing) {
            throw new UnmetPrerequisiteException(unavailable(loaderVersion));
        }
    }

    static Optional<StartupFailure> unmetBy(Class<?> launcherType, String loaderVersion) {
        try {
            launcherType.getMethod(ADD_TO_CLASS_PATH, Path.class, String[].class);
            return Optional.empty();
        } catch (NoSuchMethodException missing) {
            return Optional.of(unavailable(loaderVersion));
        }
    }

    private static StartupFailure unavailable(String loaderVersion) {
        return StartupFailure.of("Fabric Loader " + loaderVersion + " does not let mods add libraries to the class path, so modl "
                + "cannot load its libraries.", "Run a Fabric Loader version this modl release supports, or update modl, and "
                + "restart the server.");
    }
}
