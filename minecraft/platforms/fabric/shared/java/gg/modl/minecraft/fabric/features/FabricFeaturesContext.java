package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.FabricModIds;
import gg.modl.minecraft.fabric.FabricMods;
import gg.modl.minecraft.fabric.FabricServer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeaturesPluginContext;

import java.nio.file.Path;

public final class FabricFeaturesContext extends FabricFeaturesResources implements FeaturesPluginContext {
    private final FabricServer server;
    private final FabricFeatureScheduler scheduler;
    private final FabricFeaturePlayers players;

    public FabricFeaturesContext(FabricServer server, Path dataFolder, PluginLogger logger) {
        super(dataFolder);
        this.server = server;
        this.scheduler = new FabricFeatureScheduler(server, logger);
        this.players = new FabricFeaturePlayers(server);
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
        return FabricMods.versionOf(FabricModIds.MINECRAFT);
    }

    FabricServer server() {
        return server;
    }

    void shutdown() {
        scheduler.shutdown();
    }
}
