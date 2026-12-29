package gg.modl.minecraft.modded.adapter;

import gg.modl.minecraft.core.selfupdate.SelfUpdateException;
import gg.modl.minecraft.core.selfupdate.UpdateSite;
import gg.modl.minecraft.core.util.JavaRuntime;
import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.release.ArtifactKind;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

final class ModdedUpdateSite implements UpdateSite {
    private final ModdedLoader loader;

    ModdedUpdateSite(ModdedLoader loader) {
        this.loader = loader;
    }

    @Override
    public ArtifactKind artifact() {
        return loader.artifact();
    }

    @Override
    public String requirementsServer() {
        return loader.platformType().name() + "/" + loader.minecraftVersion();
    }

    @Override
    public Map<String, @Nullable String> installedVersions() {
        Map<String, @Nullable String> versions = new HashMap<>();
        versions.put(PluginRequirements.JAVA, String.valueOf(JavaRuntime.currentFeatureVersion()));
        versions.put(loader.loaderModId(), loader.modVersion(loader.loaderModId()));
        versions.put(PluginRequirements.PACKET_EVENTS, loader.modVersion(PluginRequirements.PACKET_EVENTS));
        return versions;
    }

    @Override
    public Path runningJar() throws SelfUpdateException {
        return loader.modJar().orElseThrow(SelfUpdateException::withoutJar);
    }
}
