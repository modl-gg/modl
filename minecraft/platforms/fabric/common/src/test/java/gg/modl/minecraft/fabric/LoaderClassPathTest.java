package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.boot.StartupFailure;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoaderClassPathTest {
    @Test
    void theSupportedLoaderLetsModsAddLibraries() {
        assertFalse(LoaderClassPath.unmetBy(FabricLauncher.class, "0.20.1").isPresent());
    }

    @Test
    void aLoaderWithoutClassPathAccessFailsClosedNamingItsVersion() {
        Optional<StartupFailure> unmet = LoaderClassPath.unmetBy(LauncherWithoutClassPath.class, "0.99.0");

        assertTrue(unmet.isPresent());
        assertEquals("Fabric Loader 0.99.0 does not let mods add libraries to the class path, so modl cannot load its libraries.",
                unmet.get().getReason());
    }

    @SuppressWarnings("unused")
    private interface LauncherWithoutClassPath {
        void addToClassPath(String path);
    }
}
