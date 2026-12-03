package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class PlayerInventoryMirror {

    public static final int PLAYER_WINDOW_ID = 0;
    public static final int PLAYER_INVENTORY_WINDOW_ID = -2;

    static final int PLAYER_WINDOW_SIZE = 46;

    private static final int HOTBAR_SIZE = 9;
    private static final int MAIN_INVENTORY_END = 36;
    private static final int ARMOR_END = 40;
    private static final int OFFHAND_INVENTORY_SLOT = 40;
    private static final int HOTBAR_MENU_SLOT = 36;
    private static final int FEET_MENU_SLOT = 8;
    private static final int OFFHAND_MENU_SLOT = 45;

    private final Map<UUID, EncodedContents> contents = new ConcurrentHashMap<>();
    private final AtomicBoolean failureReported = new AtomicBoolean();

    public static boolean isMirrored(PacketTypeCommon type) {
        return type == PacketType.Play.Server.WINDOW_ITEMS
            || type == PacketType.Play.Server.SET_SLOT
            || type == PacketType.Play.Server.SET_PLAYER_INVENTORY;
    }

    public void record(UUID player, PacketSendEvent event) {
        try {
            record(player, EncodedPacket.copyOf(event));
        } catch (RuntimeException e) {
            contents.remove(player);
            reportOnce("A player inventory packet could not be mirrored", e);
        }
    }

    public Optional<WrapperPlayServerWindowItems> contentsPacket(UUID player) {
        EncodedContents current = contents.get(player);
        if (current == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(current.decode());
        } catch (RuntimeException e) {
            reportOnce("The mirrored player inventory could not be decoded", e);
            return Optional.empty();
        }
    }

    public void forget(UUID player) {
        contents.remove(player);
    }

    static int menuSlotOf(int inventorySlot) {
        if (inventorySlot >= 0 && inventorySlot < HOTBAR_SIZE) {
            return HOTBAR_MENU_SLOT + inventorySlot;
        }
        if (inventorySlot >= HOTBAR_SIZE && inventorySlot < MAIN_INVENTORY_END) {
            return inventorySlot;
        }
        if (inventorySlot >= MAIN_INVENTORY_END && inventorySlot < ARMOR_END) {
            return FEET_MENU_SLOT - (inventorySlot - MAIN_INVENTORY_END);
        }
        if (inventorySlot == OFFHAND_INVENTORY_SLOT) {
            return OFFHAND_MENU_SLOT;
        }
        return -1;
    }

    private void record(UUID player, EncodedPacket packet) {
        PacketTypeCommon type = packet.type();
        if (type == PacketType.Play.Server.WINDOW_ITEMS) {
            recordWindowItems(player, packet);
        } else if (type == PacketType.Play.Server.SET_SLOT) {
            recordSetSlot(player, packet);
        } else if (type == PacketType.Play.Server.SET_PLAYER_INVENTORY) {
            recordInventorySlot(player, menuSlotOf(packet.headerReader().readVarInt()), packet);
        }
    }

    private void recordWindowItems(UUID player, EncodedPacket packet) {
        PacketWrapper<?> header = packet.headerReader();
        int windowId = header.readContainerId();
        if (windowId == PLAYER_WINDOW_ID) {
            contents.put(player, new EncodedContents(packet, readStateId(packet, header)));
        }
    }

    private void recordSetSlot(UUID player, EncodedPacket packet) {
        PacketWrapper<?> header = packet.headerReader();
        int windowId = packet.isAtLeast(ServerVersion.V_1_21_2) ? header.readContainerId() : header.readByte();
        int stateId = readStateId(packet, header);
        int slot = header.readShort();
        if (windowId == PLAYER_WINDOW_ID) {
            EncodedContents current = contents.get(player);
            if (current != null) {
                current.setSlot(slot, packet, stateId);
            }
        } else if (windowId == PLAYER_INVENTORY_WINDOW_ID) {
            recordInventorySlot(player, menuSlotOf(slot), packet);
        }
    }

    private void recordInventorySlot(UUID player, int menuSlot, EncodedPacket packet) {
        EncodedContents current = contents.get(player);
        if (current != null && menuSlot >= 0) {
            current.setSlot(menuSlot, packet);
        }
    }

    private static int readStateId(EncodedPacket packet, PacketWrapper<?> header) {
        return packet.isAtLeast(ServerVersion.V_1_17_1) ? header.readVarInt() : 0;
    }

    private void reportOnce(String message, RuntimeException failure) {
        if (failureReported.compareAndSet(false, true)) {
            log.debug(message, failure);
        }
    }

    private static final class EncodedContents {

        private final EncodedPacket windowItems;
        private final EncodedPacket[] slots = new EncodedPacket[PLAYER_WINDOW_SIZE];
        private int stateId;

        private EncodedContents(EncodedPacket windowItems, int stateId) {
            this.windowItems = windowItems;
            this.stateId = stateId;
        }

        private synchronized void setSlot(int menuSlot, EncodedPacket packet, int newStateId) {
            setSlot(menuSlot, packet);
            stateId = newStateId;
        }

        private synchronized void setSlot(int menuSlot, EncodedPacket packet) {
            if (menuSlot >= 0 && menuSlot < slots.length) {
                slots[menuSlot] = packet;
            }
        }

        private WrapperPlayServerWindowItems decode() {
            EncodedPacket[] slotUpdates;
            int currentStateId;
            synchronized (this) {
                slotUpdates = slots.clone();
                currentStateId = stateId;
            }
            List<ItemStack> items = new ArrayList<>(windowItems.decodeInto(
                new WrapperPlayServerWindowItems(PLAYER_WINDOW_ID, currentStateId, new ArrayList<>(), ItemStack.EMPTY)).getItems());
            for (int slot = 0; slot < slotUpdates.length && slot < items.size(); slot++) {
                EncodedPacket update = slotUpdates[slot];
                if (update != null) {
                    items.set(slot, slotItem(update));
                }
            }
            return new WrapperPlayServerWindowItems(PLAYER_WINDOW_ID, currentStateId, items, ItemStack.EMPTY);
        }

        private static ItemStack slotItem(EncodedPacket update) {
            if (update.type() == PacketType.Play.Server.SET_PLAYER_INVENTORY) {
                return update.decodeInto(new WrapperPlayServerSetPlayerInventory(0, ItemStack.EMPTY)).getStack();
            }
            return update.decodeInto(new WrapperPlayServerSetSlot(PLAYER_WINDOW_ID, 0, 0, ItemStack.EMPTY)).getItem();
        }
    }
}
