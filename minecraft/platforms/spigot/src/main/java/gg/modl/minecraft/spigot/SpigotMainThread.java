package gg.modl.minecraft.spigot;

import gg.modl.minecraft.spigot.features.folia.FoliaScheduler;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class SpigotMainThread {
    private final JavaPlugin plugin;
    private final FoliaScheduler foliaScheduler;
    private final boolean folia;

    public SpigotMainThread(JavaPlugin plugin, FoliaScheduler foliaScheduler, boolean folia) {
        this.plugin = plugin;
        this.foliaScheduler = foliaScheduler;
        this.folia = folia;
    }

    public void run(Runnable task) {
        if (!folia && Bukkit.isPrimaryThread()) task.run();
        else runNextTick(task);
    }

    public void runNextTick(Runnable task) {
        if (!plugin.isEnabled()) return;
        if (folia) foliaScheduler.runGlobal(task);
        else Bukkit.getScheduler().runTask(plugin, task);
    }
}
