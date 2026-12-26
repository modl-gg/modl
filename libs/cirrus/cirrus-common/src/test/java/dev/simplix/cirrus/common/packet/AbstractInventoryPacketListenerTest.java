package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.exception.PacketProcessException;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow.WindowClickType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import dev.simplix.cirrus.common.service.AbstractPacketMenuBuildService;
import dev.simplix.cirrus.inventory.InventoryTracker;
import dev.simplix.cirrus.inventory.InventoryTracker.TrackedInventory;
import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menus;
import dev.simplix.cirrus.menus.SimpleMenu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.text.CirrusChatElement;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbstractInventoryPacketListenerTest {

    private static final UUID USER_UUID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID HANDLE_UUID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @BeforeEach
    void setUpPacketEventsApi() {
        PacketEvents.setAPI(new TestPacketEventsApi());
    }

    @AfterEach
    void clearPacketEventsApi() {
        PacketEvents.setAPI(null);
        Menus.remove(HANDLE_UUID);
    }

    @Test
    void aClickOnThePlayerInventoryPartResyncsThePlayerInventory() throws Exception {
        assertClickResyncs(30, 0, WindowClickType.PICKUP);
    }

    @Test
    void aNumberKeySwapResyncsThePlayerInventory() throws Exception {
        assertClickResyncs(3, 0, WindowClickType.SWAP);
    }

    @Test
    void aDoubleClickCollectResyncsThePlayerInventory() throws Exception {
        assertClickResyncs(3, 0, WindowClickType.PICKUP_ALL);
    }

    @Test
    void aDropKeyResyncsThePlayerInventory() throws Exception {
        assertClickResyncs(3, 0, WindowClickType.THROW);
    }

    @Test
    void aPlainClickOnAMenuItemLeavesThePlayerInventoryAlone() throws Exception {
        RecordingMenuBuildService menuBuildService = clicked(3, 0, WindowClickType.PICKUP);

        assertTrue(menuBuildService.resyncs.isEmpty());
        assertEquals(1, menuBuildService.clicks.size());
    }

    @Test
    void aClickOnASupersededWindowIsIgnored() throws Exception {
        ServerPlayerHandle playerHandle = new ServerPlayerHandle(HANDLE_UUID);
        InventoryTracker tracker = new InventoryTracker();
        RecordingMenuBuildService menuBuildService = new RecordingMenuBuildService();
        TrackedInventory superseded = trackedWindow(101, null);
        tracker.open(HANDLE_UUID, superseded);
        tracker.open(HANDLE_UUID, trackedWindow(102, null));
        TestPacketReceiveEvent event = new TestPacketReceiveEvent(TestUsers.withUuid(HANDLE_UUID), playerHandle);

        new TestListener(playerHandle, tracker, menuBuildService)
            .handleClickWindow(event, superseded.windowId(), 3, 0, WindowClickType.PICKUP, Optional.empty());

        assertFalse(event.isCancelled());
        assertTrue(menuBuildService.clicks.isEmpty());
        assertTrue(menuBuildService.resyncs.isEmpty());
    }

    @Test
    void aCloseOfASupersededWindowKeepsTheCurrentMenu() throws Exception {
        ServerPlayerHandle playerHandle = new ServerPlayerHandle(HANDLE_UUID);
        InventoryTracker tracker = new InventoryTracker();
        DisplayedMenu supersededMenu = displayedMenu(101, 1L);
        DisplayedMenu currentMenu = displayedMenu(102, 2L);
        tracker.open(HANDLE_UUID, trackedWindow(101, supersededMenu));
        tracker.open(HANDLE_UUID, trackedWindow(102, currentMenu));
        Menus.register(HANDLE_UUID, currentMenu);
        TestPacketReceiveEvent event = new TestPacketReceiveEvent(TestUsers.withUuid(HANDLE_UUID), playerHandle);

        new TestListener(playerHandle, tracker, new RecordingMenuBuildService()).handleCloseWindow(event, 101);

        assertSame(currentMenu, Menus.of(HANDLE_UUID).orElseThrow(AssertionError::new));
        assertFalse(currentMenu.closed().get());
        assertTrue(tracker.get(HANDLE_UUID, 102).isPresent());
    }

    @Test
    void theRestoredMenuIsEncodedForTheMenuPlayersVersionNotTheConnectionsClientVersion() throws Exception {
        clickMenuOf(ClientVersion.V_1_21);

        WrapperPlayServerWindowItems restored = onlyWindowItems();
        assertEquals(101, restored.getWindowId());
        assertEquals(CirrusInventoryType.GENERIC_9X2.size(), restored.getItems().size());
        assertEquals(ItemTypes.LIME_DYE, restored.getItems().get(3).getType());
    }

    @Test
    void aClickClearsTheCursorOfANewerPlayerWithTheRestoredMenu() throws Exception {
        clickMenuOf(ClientVersion.V_1_21_4);

        assertTrue(onlyWindowItems().getCarriedItem().orElseThrow(AssertionError::new).isEmpty());
        assertTrue(sent(WrapperPlayServerSetSlot.class).isEmpty());
    }

    @Test
    void aClickClearsTheCursorOfAPlayerBefore1171WithItsOwnPacket() throws Exception {
        clickMenuOf(ClientVersion.V_1_16_4);

        assertEquals(101, onlyWindowItems().getWindowId());
        List<WrapperPlayServerSetSlot> cursor = sent(WrapperPlayServerSetSlot.class);
        assertEquals(1, cursor.size());
        assertEquals(-1, cursor.get(0).getWindowId());
        assertEquals(-1, cursor.get(0).getSlot());
        assertTrue(cursor.get(0).getItem().isEmpty());
    }

    private static void clickMenuOf(ClientVersion version) throws Exception {
        ServerPlayerHandle playerHandle = new ServerPlayerHandle(HANDLE_UUID);
        InventoryTracker tracker = new InventoryTracker();
        DisplayedMenu menu = new DisplayedMenu(
            new SimpleMenu(), 101, playerAt(version, playerHandle), null, 1L, new AtomicBoolean());
        TrackedInventory tracked = trackedWindow(101, menu);
        tracked.mutableItems()[3] = new CirrusItem(CirrusItemType.of("minecraft:lime_dye"));
        tracker.open(HANDLE_UUID, tracked);
        User connection = TestUsers.withUuid(HANDLE_UUID);
        connection.setClientVersion(ClientVersion.V_1_8);
        TestPacketReceiveEvent event = new TestPacketReceiveEvent(connection, playerHandle);

        new TestListener(playerHandle, tracker, new RecordingMenuBuildService())
            .handleClickWindow(event, 101, 3, 0, WindowClickType.PICKUP, Optional.empty());
    }

    private static WrapperPlayServerWindowItems onlyWindowItems() {
        List<WrapperPlayServerWindowItems> restored = sent(WrapperPlayServerWindowItems.class);
        assertEquals(1, restored.size());
        return restored.get(0);
    }

    private static <T extends PacketWrapper<?>> List<T> sent(Class<T> type) {
        RecordingPlayerManager playerManager = (RecordingPlayerManager) PacketEvents.getAPI().getPlayerManager();
        List<T> packets = new ArrayList<>();
        for (PacketWrapper<?> packet : playerManager.sent()) {
            if (type.isInstance(packet)) {
                packets.add(type.cast(packet));
            }
        }
        return packets;
    }

    private static CirrusPlayerWrapper playerAt(ClientVersion version, Object handle) {
        return (CirrusPlayerWrapper) Proxy.newProxyInstance(
            CirrusPlayerWrapper.class.getClassLoader(),
            new Class<?>[]{CirrusPlayerWrapper.class},
            (proxy, method, arguments) -> switch (method.getName()) {
                case "protocolVersion" -> version.getProtocolVersion();
                case "handle" -> handle;
                case "uuid" -> HANDLE_UUID;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == arguments[0];
                case "toString" -> "player";
                default -> null;
            });
    }

    private static void assertClickResyncs(int slot, int button, WindowClickType clickType) throws Exception {
        RecordingMenuBuildService menuBuildService = clicked(slot, button, clickType);

        assertEquals(1, menuBuildService.resyncs.size());
        assertEquals(HANDLE_UUID, menuBuildService.resyncs.get(0));
        assertEquals(1, menuBuildService.clicks.size());
    }

    private static RecordingMenuBuildService clicked(int slot, int button, WindowClickType clickType) throws Exception {
        ServerPlayerHandle playerHandle = new ServerPlayerHandle(HANDLE_UUID);
        InventoryTracker tracker = new InventoryTracker();
        RecordingMenuBuildService menuBuildService = new RecordingMenuBuildService();
        tracker.open(HANDLE_UUID, trackedWindow(101, null));
        TestPacketReceiveEvent event = new TestPacketReceiveEvent(TestUsers.withUuid(HANDLE_UUID), playerHandle);

        new TestListener(playerHandle, tracker, menuBuildService)
            .handleClickWindow(event, 101, slot, button, clickType, Optional.empty());

        assertTrue(event.isCancelled());
        return menuBuildService;
    }

    private static TrackedInventory trackedWindow(int windowId, DisplayedMenu displayedMenu) {
        return new TrackedInventory(
            windowId,
            CirrusInventoryType.GENERIC_9X2,
            CirrusChatElement.empty(),
            new CirrusBaseItemStack[CirrusInventoryType.GENERIC_9X2.size()],
            displayedMenu,
            new AtomicInteger());
    }

    private static DisplayedMenu displayedMenu(int windowId, long id) {
        return new DisplayedMenu(new SimpleMenu(), windowId, null, null, id, new AtomicBoolean());
    }

    @Test
    void resolvePlayerUuidFallsBackToPlayerHandleWhenUserUuidMissing() throws Exception {
        ServerPlayerHandle playerHandle = new ServerPlayerHandle(HANDLE_UUID);
        TestPacketReceiveEvent event = new TestPacketReceiveEvent(TestUsers.withUuid(null), playerHandle);

        UUID resolved = new TestListener(playerHandle).resolve(event);

        assertEquals(HANDLE_UUID, resolved);
    }

    @Test
    void resolvePlayerUuidPrefersPlayerHandleWhenUserUuidDiffers() throws Exception {
        ServerPlayerHandle playerHandle = new ServerPlayerHandle(HANDLE_UUID);
        TestPacketReceiveEvent event = new TestPacketReceiveEvent(TestUsers.withUuid(USER_UUID), playerHandle);

        UUID resolved = new TestListener(playerHandle).resolve(event);

        assertEquals(HANDLE_UUID, resolved);
    }

    @Test
    void resolvePlayerUuidFallsBackToUserUuidWhenPlayerHandleMissing() throws Exception {
        TestPacketReceiveEvent event = new TestPacketReceiveEvent(TestUsers.withUuid(USER_UUID), null);

        UUID resolved = new TestListener(null).resolve(event);

        assertEquals(USER_UUID, resolved);
    }

    private static final class TestListener extends AbstractInventoryPacketListener {

        private final ServerPlayerHandle expectedHandle;

        private TestListener(ServerPlayerHandle expectedHandle) {
            this(expectedHandle, new InventoryTracker(), new RecordingMenuBuildService());
        }

        private TestListener(ServerPlayerHandle expectedHandle, InventoryTracker tracker, RecordingMenuBuildService menuBuildService) {
            super(tracker, menuBuildService);
            this.expectedHandle = expectedHandle;
        }

        private UUID resolve(PacketReceiveEvent event) throws Exception {
            Method method = AbstractInventoryPacketListener.class.getDeclaredMethod("resolvePlayerUuid", PacketReceiveEvent.class);
            method.setAccessible(true);
            return (UUID) method.invoke(this, event);
        }

        @Override
        protected UUID getPlayerUuid(Object playerHandle) {
            if (expectedHandle == null || playerHandle != expectedHandle) {
                return null;
            }
            return expectedHandle.uuid;
        }
    }

    private static final class RecordingMenuBuildService extends AbstractPacketMenuBuildService {

        private final List<UUID> resyncs = new ArrayList<>();
        private final List<CirrusClickType> clicks = new ArrayList<>();

        @Override
        public void resyncPlayerInventory(UUID playerUuid, Object playerHandle) {
            resyncs.add(playerUuid);
        }

        @Override
        public void handleClick(TrackedInventory tracked, int slot, CirrusClickType clickType) {
            clicks.add(clickType);
        }

        @Override
        protected UUID getPlayerUuid(CirrusPlayerWrapper playerWrapper) {
            return null;
        }
    }

    private static final class TestPacketReceiveEvent extends PacketReceiveEvent {

        private TestPacketReceiveEvent(User user, Object playerHandle) throws PacketProcessException {
            super(0, (PacketTypeCommon) null, ServerVersion.V_1_21_4, null, user, playerHandle, new Object());
        }
    }

    private static final class ServerPlayerHandle {
        private final UUID uuid;

        private ServerPlayerHandle(UUID uuid) {
            this.uuid = uuid;
        }
    }
}
