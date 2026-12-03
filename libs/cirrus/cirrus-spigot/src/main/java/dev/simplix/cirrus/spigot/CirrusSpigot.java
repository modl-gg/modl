package dev.simplix.cirrus.spigot;

import dev.simplix.cirrus.common.CirrusRegistration;
import dev.simplix.cirrus.service.MenuBuildService;
import dev.simplix.cirrus.service.RunSyncService;
import dev.simplix.cirrus.spigot.listener.SpigotInventoryPacketListener;
import dev.simplix.cirrus.spigot.listener.SpigotQuitListener;
import dev.simplix.cirrus.spigot.menubuilder.SpigotMenuBuildService;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

@RequiredArgsConstructor
public class CirrusSpigot {

    private final JavaPlugin plugin;

    public CirrusRegistration init() {
        CirrusRegistration registration = new CirrusRegistration();
        try {
            register(registration);
        } catch (RuntimeException | LinkageError failure) {
            registration.close();
            throw failure;
        }
        return registration;
    }

    private void register(CirrusRegistration registration) {
        SpigotScheduler scheduler = SpigotScheduler.create(plugin);
        SpigotMenuBuildService menuBuildService = new SpigotMenuBuildService(scheduler);
        registration.registerService(MenuBuildService.class, menuBuildService);
        registration.registerService(RunSyncService.class, scheduler::run);
        registration.onClose(menuBuildService::closeAllMenus);

        SpigotQuitListener quitListener = new SpigotQuitListener(menuBuildService);
        Bukkit.getPluginManager().registerEvents(quitListener, plugin);
        registration.onClose(() -> HandlerList.unregisterAll(quitListener));

        registration.registerPacketListener(
            new SpigotInventoryPacketListener(menuBuildService.getInventoryTracker(), menuBuildService));
    }
}
