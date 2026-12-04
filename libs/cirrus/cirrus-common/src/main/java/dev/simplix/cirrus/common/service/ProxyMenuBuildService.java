package dev.simplix.cirrus.common.service;

import dev.simplix.cirrus.common.packet.PlayerInventoryMirror;
import java.util.UUID;
import lombok.Getter;

public abstract class ProxyMenuBuildService extends AbstractPacketMenuBuildService {

    @Getter
    private final PlayerInventoryMirror inventoryMirror = new PlayerInventoryMirror();

    @Override
    public void resyncPlayerInventory(UUID playerUuid, Object playerHandle) {
        inventoryMirror.contentsPacket(playerUuid).ifPresent(packet -> sendPacketToHandle(playerHandle, packet));
    }

    @Override
    public void forgetPlayer(UUID playerUuid) {
        super.forgetPlayer(playerUuid);
        inventoryMirror.forget(playerUuid);
    }
}
