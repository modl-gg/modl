package gg.modl.minecraft.modded.adapter.features;

import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;

import java.util.UUID;

interface InventoryLocks {
    boolean locksInventory(UUID uuid);

    boolean locksDrops(UUID uuid);

    default boolean allowsAction(UUID uuid, ServerboundPlayerActionPacket.Action action) {
        return switch (action) {
            case DROP_ITEM, DROP_ALL_ITEMS -> !locksDrops(uuid);
            case SWAP_ITEM_WITH_OFFHAND -> !locksInventory(uuid);
            default -> true;
        };
    }
}
