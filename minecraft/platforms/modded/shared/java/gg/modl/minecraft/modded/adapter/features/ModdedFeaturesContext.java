package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeaturesPluginContext;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import gg.modl.minecraft.modded.features.ModdedFeaturesResources;

import java.nio.file.Path;

public final class ModdedFeaturesContext extends ModdedFeaturesResources implements FeaturesPluginContext {
    private final ModdedServer server;
    private final ModdedFeatureScheduler scheduler;
    private final ModdedFeaturePlayers players;
    private final String minecraftVersion;

    public ModdedFeaturesContext(ModdedServer server, Path dataFolder, PluginLogger logger, String minecraftVersion) {
        super(dataFolder);
        this.minecraftVersion = minecraftVersion;
        this.server = server;
        this.scheduler = new ModdedFeatureScheduler(server, logger);
        this.players = new ModdedFeaturePlayers(server);
    }

    @Override
    public FeatureScheduler getScheduler() {
        return scheduler;
    }

    @Override
    public FeaturePlayerProvider getPlayerProvider() {
        return players;
    }

    @Override
    public String getMinecraftVersion() {
        return minecraftVersion;
    }

    ModdedServer server() {
        return server;
    }

    void shutdown() {
        scheduler.shutdown();
    }
}
