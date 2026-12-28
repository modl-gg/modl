package gg.modl.minecraft.spigot.boot;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.PluginHost;
import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.ServerPropertiesFile;
import gg.modl.minecraft.core.packet.PacketEventsRequirement;
import gg.modl.minecraft.core.packet.PacketInterceptionPolicy;
import gg.modl.minecraft.core.selfupdate.UpdateSite;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.spigot.SpigotMainThread;
import gg.modl.minecraft.spigot.features.folia.FoliaScheduler;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public final class SpigotPluginHost implements PluginHost {
    private final JavaPlugin plugin;
    private final PluginLogger logger;
    private final SpigotMainThread mainThread;
    private final Supplier<File> pluginFile;

    public SpigotPluginHost(JavaPlugin plugin, Supplier<File> pluginFile, PluginLogger logger) {
        this.plugin = plugin;
        this.pluginFile = pluginFile;
        this.logger = logger;
        this.mainThread = new SpigotMainThread(plugin, new FoliaScheduler(plugin), FoliaScheduler.isFolia());
    }

    @Override
    public PlatformType platformType() {
        return PlatformType.SPIGOT;
    }

    @Override
    public Path dataFolder() {
        return plugin.getDataFolder().toPath();
    }

    @Override
    public PluginLogger logger() {
        return logger;
    }

    @Override
    public void runOnMainThread(Runnable task) {
        mainThread.run(task);
    }

    @Override
    public Optional<StartupFailure> unmetRequirement() {
        return PacketEventsRequirement.unmetBy(installedPacketEventsVersion());
    }

    @Override
    public Set<Integer> gamePorts() {
        return Collections.singleton(plugin.getServer().getPort());
    }

    @Override
    public Set<Integer> rconPorts() {
        return ServerPropertiesFile.in(Paths.get("")).rconPorts();
    }

    @Override
    public UpdateSite updateSite() {
        return new SpigotUpdateSite(plugin.getServer(), pluginFile, this::installedPacketEventsVersion);
    }

    public Optional<StartupFailure> failedPacketEvents() {
        Plugin packetEvents = packetEvents();
        if (packetEvents == null || packetEvents.isEnabled()) return Optional.empty();
        return Optional.of(PacketEventsRequirement.failedToStart(packetEvents.getDescription().getVersion()));
    }

    private @Nullable String installedPacketEventsVersion() {
        Plugin packetEvents = packetEvents();
        return packetEvents == null ? null : packetEvents.getDescription().getVersion();
    }

    private @Nullable Plugin packetEvents() {
        return plugin.getServer().getPluginManager().getPlugin(PacketInterceptionPolicy.PACKETEVENTS_PLUGIN_ID);
    }
}
