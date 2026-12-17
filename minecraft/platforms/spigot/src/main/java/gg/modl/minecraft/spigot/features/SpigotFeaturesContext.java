package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeaturesPluginContext;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.spigot.SpigotChat;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public class SpigotFeaturesContext extends SpigotFeaturesResources implements FeaturesPluginContext {
    @Getter private final FeatureScheduler scheduler;
    @Getter private final FeaturePlayerProvider playerProvider;

    public SpigotFeaturesContext(JavaPlugin plugin, SpigotChat chat) {
        super(plugin);
        this.scheduler = new SpigotFeatureScheduler(plugin);
        this.playerProvider = new SpigotPlayerProvider(chat);
    }

    @Override
    public String getMinecraftVersion() {
        return MinecraftRelease.of(Bukkit.getBukkitVersion());
    }
}
