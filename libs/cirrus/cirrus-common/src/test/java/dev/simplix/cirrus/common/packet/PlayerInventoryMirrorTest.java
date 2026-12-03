package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.exception.PacketProcessException;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerInventoryMirrorTest {

    private static final UUID PLAYER = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final ServerVersion VERSION = ServerVersion.V_1_21_4;

    private User user;

    @BeforeEach
    void setUpPacketEventsApi() {
        PacketEvents.setAPI(new TestPacketEventsApi());
        user = new User(null, ConnectionState.PLAY, ClientVersion.V_1_21_4, new UserProfile(PLAYER, "player"));
    }

    @AfterEach
    void clearPacketEventsApi() {
        PacketEvents.setAPI(null);
    }

    @Test
    void slotUpdatesAfterTheContentsAreReplayedAsOneContentsPacket() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        mirror.record(PLAYER, sent(new WrapperPlayServerWindowItems(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 4, emptyPlayerWindow(), ItemStack.EMPTY)));
        mirror.record(PLAYER, sent(new WrapperPlayServerSetSlot(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 5, 36, item(ItemTypes.DIAMOND_SWORD))));
        mirror.record(PLAYER, sent(new WrapperPlayServerSetSlot(
            PlayerInventoryMirror.PLAYER_INVENTORY_WINDOW_ID, 0, 1, item(ItemTypes.APPLE))));
        mirror.record(PLAYER, sent(new WrapperPlayServerSetPlayerInventory(40, item(ItemTypes.SHIELD))));

        WrapperPlayServerWindowItems packet = mirror.contentsPacket(PLAYER).orElseThrow(AssertionError::new);

        assertEquals(PlayerInventoryMirror.PLAYER_WINDOW_ID, packet.getWindowId());
        assertEquals(5, packet.getStateId());
        assertEquals(PlayerInventoryMirror.PLAYER_WINDOW_SIZE, packet.getItems().size());
        assertEquals(ItemTypes.DIAMOND_SWORD, packet.getItems().get(36).getType());
        assertEquals(ItemTypes.APPLE, packet.getItems().get(37).getType());
        assertEquals(ItemTypes.SHIELD, packet.getItems().get(45).getType());
        assertTrue(packet.getItems().get(0).isEmpty());
    }

    @Test
    void theLatestUpdateOfASlotWins() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        mirror.record(PLAYER, sent(new WrapperPlayServerWindowItems(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 1, emptyPlayerWindow(), ItemStack.EMPTY)));
        mirror.record(PLAYER, sent(new WrapperPlayServerSetSlot(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 2, 36, item(ItemTypes.DIAMOND_SWORD))));
        mirror.record(PLAYER, sent(new WrapperPlayServerSetPlayerInventory(0, item(ItemTypes.APPLE))));

        WrapperPlayServerWindowItems packet = mirror.contentsPacket(PLAYER).orElseThrow(AssertionError::new);

        assertEquals(ItemTypes.APPLE, packet.getItems().get(36).getType());
        assertEquals(2, packet.getStateId());
    }

    @Test
    void recordingKeepsTheEncodedItemsWithoutDecodingThem() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        mirror.record(PLAYER, sent(new WrapperPlayServerWindowItems(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 1, emptyPlayerWindow(), ItemStack.EMPTY)));
        PacketWrapper<?> itemless = PacketWrapper.createUniversalPacketWrapper(UnpooledByteBufAllocationHelper.buffer(), VERSION);
        itemless.writeContainerId(PlayerInventoryMirror.PLAYER_WINDOW_ID);
        itemless.writeVarInt(2);
        itemless.writeShort(36);

        mirror.record(PLAYER, new EncodedSendEvent(PacketType.Play.Server.SET_SLOT, user, itemless.getBuffer()));
        assertFalse(mirror.contentsPacket(PLAYER).isPresent());

        mirror.record(PLAYER, sent(new WrapperPlayServerSetSlot(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 3, 36, item(ItemTypes.APPLE))));
        WrapperPlayServerWindowItems packet = mirror.contentsPacket(PLAYER).orElseThrow(AssertionError::new);

        assertEquals(ItemTypes.APPLE, packet.getItems().get(36).getType());
        assertEquals(3, packet.getStateId());
    }

    @Test
    void aPacketAnEarlierListenerChangedIsRecordedAsItWillBeSent() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        PacketSendEvent event = sent(new WrapperPlayServerWindowItems(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 1, playerWindowHolding(ItemTypes.APPLE), ItemStack.EMPTY));
        WrapperPlayServerWindowItems changed = new WrapperPlayServerWindowItems(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 2, playerWindowHolding(ItemTypes.DIAMOND_SWORD), ItemStack.EMPTY);
        changed.setServerVersion(VERSION);
        changed.buffer = event.getByteBuf();
        event.setLastUsedWrapper(changed);
        event.markForReEncode(true);

        mirror.record(PLAYER, event);

        WrapperPlayServerWindowItems packet = mirror.contentsPacket(PLAYER).orElseThrow(AssertionError::new);
        assertEquals(ItemTypes.DIAMOND_SWORD, packet.getItems().get(36).getType());
        assertEquals(2, packet.getStateId());
        assertSame(event.getByteBuf(), changed.buffer);
    }

    @Test
    void aPacketAnEarlierListenerOnlyReadIsRecordedFromTheBuffer() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        PacketSendEvent event = sent(new WrapperPlayServerWindowItems(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 1, playerWindowHolding(ItemTypes.APPLE), ItemStack.EMPTY));
        Object buffer = event.getByteBuf();
        int processIndex = ByteBufHelper.readerIndex(buffer);
        new WrapperPlayServerWindowItems(event);
        ByteBufHelper.readerIndex(buffer, processIndex);

        mirror.record(PLAYER, event);

        WrapperPlayServerWindowItems packet = mirror.contentsPacket(PLAYER).orElseThrow(AssertionError::new);
        assertEquals(ItemTypes.APPLE, packet.getItems().get(36).getType());
        assertEquals(1, packet.getStateId());
    }

    @Test
    void containerWindowsAreNotMirrored() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        mirror.record(PLAYER, sent(new WrapperPlayServerWindowItems(101, 1, emptyPlayerWindow(), ItemStack.EMPTY)));

        assertFalse(mirror.contentsPacket(PLAYER).isPresent());
    }

    @Test
    void slotUpdatesBeforeTheContentsAreIgnored() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        mirror.record(PLAYER, sent(new WrapperPlayServerSetSlot(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 2, 36, item(ItemTypes.DIAMOND_SWORD))));

        assertFalse(mirror.contentsPacket(PLAYER).isPresent());
    }

    @Test
    void aForgottenPlayerHasNoContents() throws Exception {
        PlayerInventoryMirror mirror = new PlayerInventoryMirror();
        mirror.record(PLAYER, sent(new WrapperPlayServerWindowItems(
            PlayerInventoryMirror.PLAYER_WINDOW_ID, 1, emptyPlayerWindow(), ItemStack.EMPTY)));

        mirror.forget(PLAYER);

        assertFalse(mirror.contentsPacket(PLAYER).isPresent());
    }

    @Test
    void playerInventoryIndexesMapToTheirPlayerWindowSlots() {
        assertEquals(36, PlayerInventoryMirror.menuSlotOf(0));
        assertEquals(44, PlayerInventoryMirror.menuSlotOf(8));
        assertEquals(9, PlayerInventoryMirror.menuSlotOf(9));
        assertEquals(35, PlayerInventoryMirror.menuSlotOf(35));
        assertEquals(8, PlayerInventoryMirror.menuSlotOf(36));
        assertEquals(5, PlayerInventoryMirror.menuSlotOf(39));
        assertEquals(45, PlayerInventoryMirror.menuSlotOf(40));
        assertEquals(-1, PlayerInventoryMirror.menuSlotOf(41));
    }

    private PacketSendEvent sent(PacketWrapper<?> packet) throws PacketProcessException {
        packet.setServerVersion(VERSION);
        packet.setBuffer(UnpooledByteBufAllocationHelper.buffer());
        packet.write();
        Object buffer = packet.getBuffer();
        byte[] payload = new byte[ByteBufHelper.readableBytes(buffer)];
        ByteBufHelper.readBytes(buffer, payload);
        return new EncodedSendEvent(packet.getPacketTypeData().getPacketType(), user, UnpooledByteBufAllocationHelper.wrappedBuffer(payload));
    }

    private static List<ItemStack> emptyPlayerWindow() {
        return new ArrayList<>(Collections.nCopies(PlayerInventoryMirror.PLAYER_WINDOW_SIZE, ItemStack.EMPTY));
    }

    private static List<ItemStack> playerWindowHolding(ItemType type) {
        List<ItemStack> window = emptyPlayerWindow();
        window.set(36, item(type));
        return window;
    }

    private static ItemStack item(ItemType type) {
        return ItemStack.builder().type(type).amount(1).build();
    }

    private static final class EncodedSendEvent extends PacketSendEvent {

        private EncodedSendEvent(PacketTypeCommon type, User user, Object buffer) throws PacketProcessException {
            super(0, type, VERSION, null, user, null, buffer);
        }
    }
}
