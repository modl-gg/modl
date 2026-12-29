package gg.modl.minecraft.core.support;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.selfupdate.UpdateSite;
import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.release.ArtifactKind;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class TestUpdateSite implements UpdateSite {
    private final Path jar;
    private final @Nullable Path updateFolder;
    private final Map<String, @Nullable String> versions = new HashMap<>();
    private volatile boolean reloading;

    private TestUpdateSite(Path jar, @Nullable Path updateFolder) {
        this.jar = jar;
        this.updateFolder = updateFolder;
        versions.put(PluginRequirements.JAVA, "21");
        versions.put(PluginRequirements.PACKET_EVENTS, "2.15.1");
    }

    public static TestUpdateSite swappedAtStop(Path jar) {
        return new TestUpdateSite(jar, null);
    }

    public static TestUpdateSite withUpdateFolder(Path jar, Path updateFolder) {
        return new TestUpdateSite(jar, updateFolder);
    }

    public void installed(String name, @Nullable String version) {
        versions.put(name, version);
    }

    public void reloads() {
        reloading = true;
    }

    @Override
    public ArtifactKind artifact() {
        return ArtifactKind.PLUGIN;
    }

    @Override
    public String requirementsServer() {
        return PlatformType.SPIGOT.name();
    }

    @Override
    public Map<String, @Nullable String> installedVersions() {
        return versions;
    }

    @Override
    public Path runningJar() {
        return jar;
    }

    @Override
    public boolean usesUpdateFolder() {
        return updateFolder != null;
    }

    @Override
    public Optional<Path> updateFolder() {
        return Optional.ofNullable(updateFolder);
    }

    @Override
    public boolean reloading() {
        return reloading;
    }
}
