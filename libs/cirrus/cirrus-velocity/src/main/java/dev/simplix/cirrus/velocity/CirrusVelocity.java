package dev.simplix.cirrus.velocity;

import com.velocitypowered.api.proxy.ProxyServer;
import dev.simplix.cirrus.common.CirrusRegistration;
import dev.simplix.cirrus.service.MenuBuildService;
import dev.simplix.cirrus.velocity.listener.InventoryPacketListener;
import dev.simplix.cirrus.velocity.listener.QuitListener;
import dev.simplix.cirrus.velocity.menubuilder.VelocityMenuBuildService;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CirrusVelocity {
    private final Object plugin;
    private final ProxyServer proxyServer;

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
        VelocityMenuBuildService menuBuildService = new VelocityMenuBuildService();
        registration.registerService(MenuBuildService.class, menuBuildService);
        registration.onClose(menuBuildService::closeAllMenus);

        QuitListener quitListener = new QuitListener(menuBuildService);
        proxyServer.getEventManager().register(plugin, quitListener);
        registration.onClose(() -> proxyServer.getEventManager().unregisterListener(plugin, quitListener));

        registration.registerPacketListener(
            new InventoryPacketListener(menuBuildService.getInventoryTracker(), menuBuildService));
    }
}
