package gg.modl.minecraft.modded.adapter.menu;

import dev.simplix.cirrus.common.CirrusRegistration;
import dev.simplix.cirrus.common.packet.ProxyInventoryPacketListener;
import dev.simplix.cirrus.common.service.ProxyMenuBuildService;
import dev.simplix.cirrus.inventory.InventoryTracker;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.service.MenuBuildService;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

final class PacketMenus {
    private final CirrusRegistration registration;
    private final MenuService service;

    private PacketMenus(CirrusRegistration registration, MenuService service) {
        this.registration = registration;
        this.service = service;
    }

    static PacketMenus start(ModdedServer server) {
        CirrusRegistration registration = new CirrusRegistration();
        try {
            MenuService service = new MenuService(server);
            registration.registerService(MenuBuildService.class, service);
            registration.onClose(service::closeAllMenus);
            registration.registerPacketListener(new InventoryListener(service.getInventoryTracker(), service));
            return new PacketMenus(registration, service);
        } catch (RuntimeException | LinkageError failure) {
            registration.close();
            throw failure;
        }
    }

    CirrusPlayerWrapper wrap(ServerPlayer player) {
        return new ModdedPlayerWrapper(player);
    }

    void forget(UUID uuid) {
        service.forgetPlayer(uuid);
    }

    void close() {
        registration.close();
    }

    private static final class MenuService extends ProxyMenuBuildService {
        private final ModdedServer server;

        private MenuService(ModdedServer server) {
            this.server = server;
        }

        @Override
        protected UUID getPlayerUuid(CirrusPlayerWrapper playerWrapper) {
            return playerWrapper.uuid();
        }

        @Override
        public void resyncPlayerInventory(UUID playerUuid, Object playerHandle) {
            server.execute(() -> {
                ServerPlayer player = server.player(playerUuid);
                if (player != null) player.containerMenu.sendAllDataToRemote();
            });
        }
    }

    private static final class InventoryListener extends ProxyInventoryPacketListener {
        private InventoryListener(InventoryTracker inventoryTracker, ProxyMenuBuildService menuBuildService) {
            super(inventoryTracker, menuBuildService);
        }

        @Override
        protected @Nullable UUID getPlayerUuid(Object playerHandle) {
            return playerHandle instanceof ServerPlayer player ? player.getUUID() : null;
        }
    }
}
