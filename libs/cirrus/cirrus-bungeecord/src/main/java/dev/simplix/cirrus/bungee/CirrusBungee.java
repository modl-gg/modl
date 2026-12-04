package dev.simplix.cirrus.bungee;

import dev.simplix.cirrus.bungee.listeners.InventoryPacketListener;
import dev.simplix.cirrus.bungee.listeners.QuitListener;
import dev.simplix.cirrus.bungee.menubuilder.BungeeMenuBuildService;
import dev.simplix.cirrus.common.CirrusRegistration;
import dev.simplix.cirrus.service.MenuBuildService;
import lombok.RequiredArgsConstructor;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.plugin.PluginManager;

@RequiredArgsConstructor
public class CirrusBungee {

    private final Plugin plugin;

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
        BungeeMenuBuildService menuBuildService = new BungeeMenuBuildService();
        registration.registerService(MenuBuildService.class, menuBuildService);
        registration.onClose(menuBuildService::closeAllMenus);

        PluginManager pluginManager = ProxyServer.getInstance().getPluginManager();
        QuitListener quitListener = new QuitListener(menuBuildService);
        pluginManager.registerListener(plugin, quitListener);
        registration.onClose(() -> pluginManager.unregisterListener(quitListener));

        registration.registerPacketListener(
            new InventoryPacketListener(menuBuildService.getInventoryTracker(), menuBuildService));
    }
}
