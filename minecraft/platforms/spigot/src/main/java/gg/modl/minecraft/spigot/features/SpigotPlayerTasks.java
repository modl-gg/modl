package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.spigot.SpigotMainThread;
import gg.modl.minecraft.spigot.features.folia.FoliaScheduler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public final class SpigotPlayerTasks {
    private final JavaPlugin plugin;
    private final SpigotMainThread mainThread;
    private final FoliaScheduler foliaScheduler;
    private final boolean folia;

    public SpigotPlayerTasks(JavaPlugin plugin, SpigotMainThread mainThread, FoliaScheduler foliaScheduler, boolean folia) {
        this.plugin = plugin;
        this.mainThread = mainThread;
        this.foliaScheduler = foliaScheduler;
        this.folia = folia;
    }

    public void run(UUID uuid, Runnable task) {
        run(uuid, task, () -> {});
    }

    public void run(UUID uuid, Runnable task, Runnable gone) {
        if (!plugin.isEnabled()) {
            gone.run();
            return;
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) {
            gone.run();
            return;
        }
        if (folia) {
            if (!foliaScheduler.runForEntity(player, task, gone)) gone.run();
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            task.run();
            return;
        }
        mainThread.runNextTick(() -> {
            if (player.isOnline()) task.run();
            else gone.run();
        });
    }
}
