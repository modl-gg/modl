package gg.modl.minecraft.spigot.boot;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.selfupdate.UpdateSite;
import gg.modl.minecraft.core.util.JavaRuntime;
import gg.modl.minecraft.core.util.MethodFrame;
import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.release.ArtifactKind;
import org.bukkit.Server;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

final class SpigotUpdateSite implements UpdateSite {
    private static final String PAPER_REMAPPED = ".paper-remapped";
    private static final String RELOAD = "reload";

    private final Server server;
    private final Supplier<File> pluginFile;
    private final Supplier<@Nullable String> packetEventsVersion;

    SpigotUpdateSite(Server server, Supplier<File> pluginFile, Supplier<@Nullable String> packetEventsVersion) {
        this.server = server;
        this.pluginFile = pluginFile;
        this.packetEventsVersion = packetEventsVersion;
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
        Map<String, @Nullable String> versions = new HashMap<>();
        versions.put(PluginRequirements.JAVA, String.valueOf(JavaRuntime.currentFeatureVersion()));
        versions.put(PluginRequirements.PACKET_EVENTS, packetEventsVersion.get());
        return versions;
    }

    @Override
    public Path runningJar() {
        return installedJar(pluginFile.get().toPath().toAbsolutePath().normalize());
    }

    static Path installedJar(Path loaded) {
        Path directory = loaded.getParent();
        if (directory == null || !directory.endsWith(PAPER_REMAPPED)) return loaded;
        return directory.resolveSibling(loaded.getFileName());
    }

    @Override
    public boolean usesUpdateFolder() {
        return true;
    }

    @Override
    public Optional<Path> updateFolder() {
        String name = server.getUpdateFolder();
        return name == null || name.trim().isEmpty() ? Optional.empty() : Optional.of(server.getUpdateFolderFile().toPath());
    }

    @Override
    public boolean reloading() {
        return MethodFrame.of(server.getClass().getName(), RELOAD).isOn(Thread.currentThread().getStackTrace());
    }
}
