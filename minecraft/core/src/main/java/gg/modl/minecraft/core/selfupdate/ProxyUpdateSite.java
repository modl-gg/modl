package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.util.JavaRuntime;
import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.release.ArtifactKind;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Map;

public abstract class ProxyUpdateSite implements UpdateSite {
    private final PlatformType platformType;

    protected ProxyUpdateSite(PlatformType platformType) {
        this.platformType = platformType;
    }

    @Override
    public final ArtifactKind artifact() {
        return ArtifactKind.PLUGIN;
    }

    @Override
    public final String requirementsServer() {
        return platformType.name();
    }

    @Override
    public final Map<String, @Nullable String> installedVersions() {
        return Collections.singletonMap(PluginRequirements.JAVA, String.valueOf(JavaRuntime.currentFeatureVersion()));
    }
}
