package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowConfirmation;
import dev.simplix.cirrus.common.service.AbstractPacketMenuBuildService;
import dev.simplix.cirrus.inventory.InventoryTracker;
import dev.simplix.cirrus.inventory.InventoryTracker.TrackedInventory;
import dev.simplix.cirrus.model.CirrusClickType;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public abstract class AbstractInventoryPacketListener extends PacketListenerAbstract {

    protected final InventoryTracker inventoryTracker;
    protected final AbstractPacketMenuBuildService menuBuildService;
    private final ClickLimiter clickLimiter = new ClickLimiter(() -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));

    protected abstract UUID getPlayerUuid(Object playerHandle);

    protected Object normalizePlayerHandle(Object playerHandle) {
        return playerHandle;
    }

    public AbstractInventoryPacketListener(InventoryTracker inventoryTracker, AbstractPacketMenuBuildService menuBuildService) {
        super(PacketListenerPriority.NORMAL);
        this.inventoryTracker = inventoryTracker;
        this.menuBuildService = menuBuildService;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            handleClickWindow(event);
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            handleCloseWindow(event);
        }
    }

    private void handleClickWindow(PacketReceiveEvent event) {
        WrapperPlayClientClickWindow wrapper = new WrapperPlayClientClickWindow(event);
        handleClickWindow(event, wrapper.getWindowId(), wrapper.getSlot(), wrapper.getButton(),
            wrapper.getWindowClickType(), wrapper.getActionNumber());
    }

    void handleClickWindow(
        PacketReceiveEvent event,
        int windowId,
        int slot,
        int button,
        WrapperPlayClientClickWindow.WindowClickType clickType,
        Optional<Integer> actionNumber) {
        UUID playerUuid = resolvePlayerUuid(event);
        if (playerUuid == null) {
            log.warn("Ignoring {} because no player context could be resolved", event.getPacketType());
            return;
        }

        Optional<TrackedInventory> trackedOpt = inventoryTracker.get(playerUuid, windowId);
        if (!trackedOpt.isPresent()) {
            return;
        }

        TrackedInventory tracked = trackedOpt.get();
        event.setCancelled(true);
        if (!clickLimiter.allows(playerUuid)) {
            return;
        }
        Object playerHandle = resolvePlayerHandle(event, tracked);
        if (playerHandle == null) {
            log.warn("Ignoring tracked {} for player {} because no player handle could be resolved", event.getPacketType(), playerUuid);
            return;
        }

        menuBuildService.restoreClickedMenu(tracked, playerHandle);
        if (actionNumber.isPresent()) {
            sendPacket(playerHandle, new WrapperPlayServerWindowConfirmation(windowId, actionNumber.get().shortValue(), false));
        }
        if (changesPlayerInventory(tracked, slot, clickType)) {
            menuBuildService.resyncPlayerInventory(playerUuid, playerHandle);
        }

        CirrusClickType cirrusClickType = ClickTypeMapper.mapClickType(clickType, button, slot);

        menuBuildService.handleClick(tracked, slot, cirrusClickType);
    }

    private static boolean changesPlayerInventory(TrackedInventory tracked, int slot, WrapperPlayClientClickWindow.WindowClickType type) {
        if (slot >= tracked.type().size()) {
            return true;
        }
        switch (type) {
            case QUICK_MOVE:
            case SWAP:
            case PICKUP_ALL:
            case QUICK_CRAFT:
            case THROW:
                return true;
            default:
                return false;
        }
    }

    private void handleCloseWindow(PacketReceiveEvent event) {
        handleCloseWindow(event, new WrapperPlayClientCloseWindow(event).getWindowId());
    }

    void handleCloseWindow(PacketReceiveEvent event, int windowId) {
        UUID playerUuid = resolvePlayerUuid(event);
        if (playerUuid == null) {
            log.warn("Ignoring {} because no player context could be resolved", event.getPacketType());
            return;
        }

        Optional<TrackedInventory> trackedOpt = inventoryTracker.get(playerUuid, windowId);
        if (trackedOpt.isPresent()) {
            TrackedInventory tracked = trackedOpt.get();
            menuBuildService.handleClose(playerUuid, tracked);
            inventoryTracker.untrack(playerUuid, windowId);
        }
    }

    protected UUID resolvePlayerUuid(User user, Object playerHandle) {
        Object normalizedHandle = normalizePlayerHandle(playerHandle);
        UUID handleUuid = getPlayerUuid(normalizedHandle);
        if (handleUuid != null) {
            if (user != null && user.getUUID() != null && !user.getUUID().equals(handleUuid)) {
                log.debug("Using live player UUID {} instead of PacketEvents user UUID {}", handleUuid, user.getUUID());
            }
            return handleUuid;
        }

        if (user != null && user.getUUID() != null) {
            return user.getUUID();
        }
        return null;
    }

    private UUID resolvePlayerUuid(PacketReceiveEvent event) {
        return resolvePlayerUuid(event.getUser(), event.getPlayer());
    }

    private Object resolvePlayerHandle(PacketReceiveEvent event, TrackedInventory tracked) {
        Object playerHandle = normalizePlayerHandle(event.getPlayer());
        if (playerHandle != null) {
            return playerHandle;
        }

        if (tracked.displayedMenu() == null || tracked.displayedMenu().player() == null) {
            return null;
        }
        return normalizePlayerHandle(tracked.displayedMenu().player().handle());
    }

    private void sendPacket(Object playerHandle, PacketWrapper<?> packet) {
        Object normalizedHandle = normalizePlayerHandle(playerHandle);
        if (normalizedHandle == null || PacketEvents.getAPI() == null) {
            return;
        }
        PacketEvents.getAPI().getPlayerManager().sendPacket(normalizedHandle, packet);
    }
}
