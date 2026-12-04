package dev.simplix.cirrus.spigot;

import java.lang.reflect.Method;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

@Slf4j
public final class SpigotScheduler {

    private static final String FOLIA_SERVER_CLASS = "io.papermc.paper.threadedregions.RegionizedServer";

    private final Plugin plugin;
    private final boolean folia;
    private final @Nullable Method globalScheduler;
    private final @Nullable Method globalRun;
    private final @Nullable Method entityScheduler;
    private final @Nullable Method entityRun;

    private SpigotScheduler(
        Plugin plugin,
        boolean folia,
        @Nullable Method globalScheduler,
        @Nullable Method globalRun,
        @Nullable Method entityScheduler,
        @Nullable Method entityRun) {
        this.plugin = plugin;
        this.folia = folia;
        this.globalScheduler = globalScheduler;
        this.globalRun = globalRun;
        this.entityScheduler = entityScheduler;
        this.entityRun = entityRun;
    }

    public static SpigotScheduler create(Plugin plugin) {
        if (!isFolia()) {
            return new SpigotScheduler(plugin, false, null, null, null, null);
        }
        Method globalScheduler = foliaMethod(Bukkit.class, "getGlobalRegionScheduler");
        Method globalRun = globalScheduler == null ? null
            : foliaMethod(globalScheduler.getReturnType(), "run", Plugin.class, Consumer.class);
        Method entityScheduler = foliaMethod(Entity.class, "getScheduler");
        Method entityRun = entityScheduler == null ? null
            : foliaMethod(entityScheduler.getReturnType(), "run", Plugin.class, Consumer.class, Runnable.class);
        return new SpigotScheduler(plugin, true, globalScheduler, globalRun, entityScheduler, entityRun);
    }

    public void run(Runnable task) {
        if (!folia) {
            Bukkit.getScheduler().runTask(plugin, task);
            return;
        }
        Method scheduler = globalScheduler;
        Method run = globalRun;
        if (scheduler == null || run == null) {
            return;
        }
        try {
            run.invoke(scheduler.invoke(null), plugin, consumerOf(task));
        } catch (ReflectiveOperationException e) {
            log.warn("Could not schedule a task on the global region", e);
        }
    }

    public void run(Player player, Runnable task) {
        if (!folia) {
            Bukkit.getScheduler().runTask(plugin, task);
            return;
        }
        Method scheduler = entityScheduler;
        Method run = entityRun;
        if (scheduler == null || run == null) {
            return;
        }
        try {
            run.invoke(scheduler.invoke(player), plugin, consumerOf(task), null);
        } catch (ReflectiveOperationException e) {
            log.warn("Could not schedule a task for player {}", player.getUniqueId(), e);
        }
    }

    private static Consumer<Object> consumerOf(Runnable task) {
        return scheduledTask -> task.run();
    }

    private static @Nullable Method foliaMethod(Class<?> owner, String name, Class<?>... parameters) {
        try {
            return owner.getMethod(name, parameters);
        } catch (NoSuchMethodException e) {
            log.warn("The Folia scheduler method {}.{} is not available, menus cannot run tasks through it", owner.getName(), name, e);
            return null;
        }
    }

    private static boolean isFolia() {
        try {
            Class.forName(FOLIA_SERVER_CLASS);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
