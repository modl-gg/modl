package gg.modl.minecraft.spigot.features.reporter.hook;

import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

final class ListenerAttachment {
    private ListenerAttachment() {
    }

    static AnticheatAttachment register(JavaPlugin plugin, Listener listener) {
        Bukkit.getPluginManager().registerEvents(listener, plugin);
        return () -> HandlerList.unregisterAll(listener);
    }
}
