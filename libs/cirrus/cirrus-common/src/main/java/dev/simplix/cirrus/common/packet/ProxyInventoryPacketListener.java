package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import dev.simplix.cirrus.common.service.ProxyMenuBuildService;
import dev.simplix.cirrus.inventory.InventoryTracker;
import java.util.UUID;

public abstract class ProxyInventoryPacketListener extends AbstractInventoryPacketListener {

    private final PlayerInventoryMirror inventoryMirror;

    protected ProxyInventoryPacketListener(InventoryTracker inventoryTracker, ProxyMenuBuildService menuBuildService) {
        super(inventoryTracker, menuBuildService);
        this.inventoryMirror = menuBuildService.getInventoryMirror();
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (!PlayerInventoryMirror.isMirrored(event.getPacketType())) {
            return;
        }
        UUID playerUuid = resolvePlayerUuid(event.getUser(), event.getPlayer());
        if (playerUuid != null) {
            inventoryMirror.record(playerUuid, event);
        }
    }
}
