package gg.modl.replay.recording;

import com.github.retrooper.packetevents.exception.PacketProcessException;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.attribute.Attributes;
import com.github.retrooper.packetevents.protocol.chat.ChatType;
import com.github.retrooper.packetevents.protocol.chat.ChatTypes;
import com.github.retrooper.packetevents.protocol.chat.LastSeenMessages;
import com.github.retrooper.packetevents.protocol.chat.filter.FilterMask;
import com.github.retrooper.packetevents.protocol.chat.message.ChatMessageLegacy;
import com.github.retrooper.packetevents.protocol.chat.message.ChatMessage_v1_16;
import com.github.retrooper.packetevents.protocol.chat.message.ChatMessage_v1_19_3;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemSwingAnimation;
import com.github.retrooper.packetevents.protocol.entity.EntityPositionData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.potion.PotionTypes;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.protocol.world.Difficulty;
import com.github.retrooper.packetevents.protocol.world.Direction;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.protocol.world.PaintingType;
import com.github.retrooper.packetevents.protocol.world.damagetype.DamageTypes;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionType;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.util.adventure.AdventureSerializer;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAnimation;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPunch;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientTeleportConfirm;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientVehicleMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerActionBar;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerAttachEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockBreakAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChangeGameState;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChatMessage;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCollectItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDamageEvent;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDeathCombatEvent;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDisguisedChat;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityPositionSync;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityStatus;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerJoinGame;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMultiBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRemoveEntityEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerRespawn;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetExperience;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnExperienceOrb;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnLivingEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnPainting;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnPlayer;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSwingAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTimeUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUnloadChunk;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAttributes;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateHealth;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import io.netty.buffer.Unpooled;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SuppressWarnings("deprecation")
class PacketHandlersTest {
    private static final ServerVersion LEGACY = ServerVersion.V_1_8_8;
    private static final ServerVersion MIDDLE = ServerVersion.V_1_16_5;
    private static final ServerVersion MODERN = ServerVersion.V_1_21_4;
    private static final Set<ServerVersion> EVERY = EnumSet.of(LEGACY, MIDDLE, MODERN);
    private static final Set<ServerVersion> ONLY_LEGACY = EnumSet.of(LEGACY);
    private static final Set<ServerVersion> ONLY_MIDDLE = EnumSet.of(MIDDLE);
    private static final Set<ServerVersion> ONLY_MODERN = EnumSet.of(MODERN);
    private static final Set<ServerVersion> BEFORE_MODERN = EnumSet.of(LEGACY, MIDDLE);
    private static final Set<ServerVersion> SINCE_MIDDLE = EnumSet.of(MIDDLE, MODERN);
    private static final Set<ServerVersion> SWING_PACKETS = EnumSet.of(ServerVersion.V_26_3, ServerVersion.V_26_4);

    private static final int TARGET = TappedRecording.TARGET_ENTITY;
    private static final int ENTITY = 7;
    private static final int VEHICLE = 300;
    private static final int OTHER_VEHICLE = 301;
    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-000000000007");
    private static final UUID NO_UUID = new UUID(0, 0);
    private static final Vector3d POSITION = new Vector3d(1.5, 64, -2.5);
    private static final String LOADED_CHUNK = "3,-2";
    private static final int STATE = 16;
    private static final int WEST_ON_THE_WIRE = 1;

    private record Row(PacketTypeCommon type, boolean received, ServerVersion version, Function<ServerVersion, Object> buffer,
                       Function<TappedRecording, List<String>> expected) {
        @Override
        public String toString() {
            return type.getName() + " on " + version.getReleaseName();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rows")
    void aPacketBecomesItsRecord(Row row) throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(row.version());
        store(tapped, 3, -2);
        List<String> chunksBefore = tapped.chunks();

        Object buffer = row.buffer().apply(row.version());
        if (row.received()) tapped.receive(row.type(), buffer);
        else tapped.send(row.type(), buffer);

        List<String> changedChunks = tapped.chunks();
        changedChunks.removeAll(chunksBefore);
        List<String> outcome = tapped.newRecords();
        outcome.addAll(changedChunks);
        assertEquals(List.of(), tapped.failures());
        assertEquals(row.expected().apply(tapped), outcome);
    }

    @Test
    void everyRegisteredPacketHasARow() {
        assertEquals(new TappedRecording(MODERN).handlers().registeredTypes(), rows().map(Row::type).collect(Collectors.toSet()));
    }

    static Stream<Row> rows() {
        return Stream.of(spawns(), entityMoves(), entityStates(), players(), chat(), target(), client(), world(), chunks()).flatMap(Function.identity());
    }

    private static Stream<Row> spawns() {
        return Stream.of(
                sent(PacketType.Play.Server.SPAWN_ENTITY, ONLY_LEGACY, version -> spawnArrow(),
                        tapped -> spawned(tapped.context().typeName(EntityTypes.ARROW), null, 90F, 45F, 0F, 5)),
                sent(PacketType.Play.Server.SPAWN_ENTITY, ONLY_MIDDLE, version -> spawnArrow(),
                        tapped -> spawned(tapped.context().typeName(EntityTypes.ARROW), ALEX, 90F, 45F, 0F, 5)),
                sent(PacketType.Play.Server.SPAWN_ENTITY, ONLY_MODERN, version -> spawnArrow(),
                        tapped -> spawned(tapped.context().typeName(EntityTypes.ARROW), ALEX, 90F, 45F, -45F, 5)),
                sent(PacketType.Play.Server.SPAWN_LIVING_ENTITY, ONLY_LEGACY, version -> spawnZombie(),
                        tapped -> Stream.concat(spawned(tapped.context().typeName(EntityTypes.ZOMBIE), NO_UUID, 90F, 45F, -45F, 0).stream(),
                                sneakingRecord().stream()).toList()),
                sent(PacketType.Play.Server.SPAWN_LIVING_ENTITY, ONLY_MIDDLE, version -> spawnZombie(),
                        tapped -> spawned(tapped.context().typeName(EntityTypes.ZOMBIE), ALEX, 90F, 45F, -45F, 0)),
                sent(PacketType.Play.Server.SPAWN_PLAYER, ONLY_LEGACY, version -> spawnPlayer(),
                        tapped -> Stream.concat(spawned(tapped.context().getPlayerType(), ALEX, 90F, 45F, 90F, 0).stream(),
                                sneakingRecord().stream()).toList()),
                sent(PacketType.Play.Server.SPAWN_PLAYER, ONLY_MIDDLE, version -> spawnPlayer(),
                        tapped -> spawned(tapped.context().getPlayerType(), ALEX, 90F, 45F, 90F, 0)),
                sent(PacketType.Play.Server.SPAWN_PAINTING, ONLY_LEGACY, version -> spawnPainting(), tapped -> painting(tapped, NO_UUID)),
                sent(PacketType.Play.Server.SPAWN_PAINTING, ONLY_MIDDLE, version -> spawnPainting(), tapped -> painting(tapped, ALEX)),
                sent(PacketType.Play.Server.SPAWN_EXPERIENCE_ORB, EVERY,
                        version -> new WrapperPlayServerSpawnExperienceOrb(ENTITY, 1.5, 64, -2.5, (short) 11),
                        tapped -> spawned(tapped.context().typeName(EntityTypes.EXPERIENCE_ORB), null, 0F, 0F, 0F, 11)),
                sent(PacketType.Play.Server.DESTROY_ENTITIES, EVERY, version -> new WrapperPlayServerDestroyEntities(ENTITY, 8),
                        tapped -> one("entityRemove", new int[]{ENTITY, 8})))
                .flatMap(Function.identity());
    }

    private static Stream<Row> entityMoves() {
        return Stream.of(
                sent(PacketType.Play.Server.ENTITY_RELATIVE_MOVE, EVERY,
                        version -> new WrapperPlayServerEntityRelativeMove(ENTITY, 0.5, -0.25, 1, true),
                        tapped -> one("entityMove", ENTITY, 2048, -1024, 4096, false, 0F, 0F, true)),
                sent(PacketType.Play.Server.ENTITY_RELATIVE_MOVE_AND_ROTATION, EVERY,
                        version -> new WrapperPlayServerEntityRelativeMoveAndRotation(ENTITY, 0.5, -0.25, 1, 90F, 45F, true),
                        tapped -> one("entityMove", ENTITY, 2048, -1024, 4096, true, 90F, 45F, true)),
                sent(PacketType.Play.Server.ENTITY_ROTATION, EVERY, version -> new WrapperPlayServerEntityRotation(ENTITY, 90F, 45F, true),
                        tapped -> one("entityMove", ENTITY, 0, 0, 0, true, 90F, 45F, true)),
                sent(PacketType.Play.Server.ENTITY_TELEPORT, EVERY, version -> new WrapperPlayServerEntityTeleport(ENTITY, POSITION, 90F, 45F, true),
                        tapped -> one("entityTeleport", ENTITY, Fixed.of(1.5), Fixed.of(64), Fixed.of(-2.5), 90F, 45F, true)),
                sent(PacketType.Play.Server.ENTITY_POSITION_SYNC, ONLY_MODERN,
                        version -> new WrapperPlayServerEntityPositionSync(ENTITY, new EntityPositionData(POSITION, Vector3d.zero(), 90F, 45F), true),
                        tapped -> one("entityTeleport", ENTITY, Fixed.of(1.5), Fixed.of(64), Fixed.of(-2.5), 90F, 45F, true)),
                sent(PacketType.Play.Server.ENTITY_HEAD_LOOK, EVERY, version -> new WrapperPlayServerEntityHeadLook(ENTITY, 90F),
                        tapped -> one("entityHead", ENTITY, 90F)),
                sent(PacketType.Play.Server.SET_PASSENGERS, SINCE_MIDDLE,
                        version -> new WrapperPlayServerSetPassengers(VEHICLE, new int[]{TARGET, ENTITY}),
                        tapped -> one("entityPassengers", VEHICLE, new int[]{TARGET, ENTITY})),
                sent(PacketType.Play.Server.ATTACH_ENTITY, ONLY_LEGACY, version -> new WrapperPlayServerAttachEntity(TARGET, VEHICLE, false),
                        tapped -> one("entityPassengers", VEHICLE, new int[]{TARGET})),
                sent(PacketType.Play.Server.ATTACH_ENTITY, SINCE_MIDDLE, version -> new WrapperPlayServerAttachEntity(ENTITY, TARGET, true),
                        tapped -> List.of()))
                .flatMap(Function.identity());
    }

    private static Stream<Row> entityStates() {
        return Stream.of(
                sent(PacketType.Play.Server.ENTITY_METADATA, EVERY, version -> new WrapperPlayServerEntityMetadata(ENTITY, sneaking()),
                        tapped -> sneakingRecord()),
                sent(PacketType.Play.Server.ENTITY_EQUIPMENT, EVERY,
                        version -> new WrapperPlayServerEntityEquipment(ENTITY, List.of(new Equipment(EquipmentSlot.MAIN_HAND, stone()))),
                        tapped -> one("entityEquipment", ENTITY, List.of(new SlotItem(1, stoneOf(tapped))))),
                sent(PacketType.Play.Server.ENTITY_ANIMATION, EVERY,
                        version -> new WrapperPlayServerEntityAnimation(ENTITY, WrapperPlayServerEntityAnimation.EntityAnimationType.SWING_MAIN_ARM),
                        tapped -> one("entityAnimation", ENTITY, EntityPackets.ANIMATION_SWING_MAIN_HAND)),
                sent(PacketType.Play.Server.ENTITY_ANIMATION, SWING_PACKETS,
                        version -> new WrapperPlayServerEntityAnimation(ENTITY, WrapperPlayServerEntityAnimation.EntityAnimationType.CRITICAL_HIT),
                        tapped -> one("entityAnimation", ENTITY, EntityPackets.ANIMATION_CRITICAL_HIT)),
                sent(PacketType.Play.Server.SWING_ANIMATION, SWING_PACKETS,
                        version -> swung(InteractionHand.MAIN_HAND, ItemSwingAnimation.Type.STAB),
                        tapped -> one("entityAnimation", ENTITY, EntityPackets.ANIMATION_SWING_MAIN_HAND)),
                sent(PacketType.Play.Server.SWING_ANIMATION, SWING_PACKETS,
                        version -> swung(InteractionHand.OFF_HAND, ItemSwingAnimation.Type.WHACK),
                        tapped -> one("entityAnimation", ENTITY, EntityPackets.ANIMATION_SWING_OFF_HAND)),
                sent(PacketType.Play.Server.SWING_ANIMATION, SWING_PACKETS,
                        version -> swung(InteractionHand.MAIN_HAND, ItemSwingAnimation.Type.NONE), tapped -> List.of()),
                sent(PacketType.Play.Server.DAMAGE_EVENT, ONLY_MODERN, version -> new WrapperPlayServerDamageEvent(ENTITY, DamageTypes.FALL, 0, 0, null),
                        tapped -> one("entityHurt", ENTITY, null)),
                sent(PacketType.Play.Server.ENTITY_STATUS, BEFORE_MODERN, version -> new WrapperPlayServerEntityStatus(ENTITY, 2),
                        tapped -> one("entityHurt", ENTITY, null)),
                sent(PacketType.Play.Server.ENTITY_STATUS, ONLY_MODERN, version -> new WrapperPlayServerEntityStatus(ENTITY, 2), tapped -> List.of()),
                sent(PacketType.Play.Server.ENTITY_STATUS, EVERY, version -> new WrapperPlayServerEntityStatus(ENTITY, 3),
                        tapped -> one("entityDeath", ENTITY)),
                sent(PacketType.Play.Server.ENTITY_EFFECT, EVERY,
                        version -> new WrapperPlayServerEntityEffect(ENTITY, PotionTypes.SPEED, 1, 600, (byte) 2),
                        tapped -> one("entityEffect", ENTITY,
                                new ModelEffect(tapped.context().effectName(PotionTypes.SPEED), 1, 600, false, false))),
                sent(PacketType.Play.Server.REMOVE_ENTITY_EFFECT, EVERY, version -> new WrapperPlayServerRemoveEntityEffect(ENTITY, PotionTypes.SPEED),
                        tapped -> one("entityEffectRemove", ENTITY, tapped.context().effectName(PotionTypes.SPEED))),
                sent(PacketType.Play.Server.COLLECT_ITEM, SINCE_MIDDLE, version -> new WrapperPlayServerCollectItem(ENTITY, TARGET, 3),
                        tapped -> one("itemPickup", ENTITY, TARGET, 3)),
                sent(PacketType.Play.Server.BLOCK_BREAK_ANIMATION, EVERY,
                        version -> new WrapperPlayServerBlockBreakAnimation(ENTITY, new Vector3i(5, 60, -5), (byte) 4),
                        tapped -> one("blockBreakProgress", ENTITY, 5, 60, -5, 4)))
                .flatMap(Function.identity());
    }

    private static Stream<Row> players() {
        return Stream.of(
                sent(PacketType.Play.Server.PLAYER_INFO, BEFORE_MODERN,
                        version -> new WrapperPlayServerPlayerInfo(WrapperPlayServerPlayerInfo.Action.ADD_PLAYER,
                                new WrapperPlayServerPlayerInfo.PlayerData(null, alex(), GameMode.CREATIVE, 20)),
                        tapped -> one("playerInfo", alexListed())),
                sent(PacketType.Play.Server.PLAYER_INFO_UPDATE, ONLY_MODERN,
                        version -> new WrapperPlayServerPlayerInfoUpdate(
                                EnumSet.of(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                                        WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_GAME_MODE,
                                        WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED,
                                        WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LATENCY,
                                        WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_DISPLAY_NAME),
                                new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(alex(), true, 20, GameMode.CREATIVE, null, null)),
                        tapped -> one("playerInfo", alexListed())),
                sent(PacketType.Play.Server.PLAYER_INFO_REMOVE, ONLY_MODERN, version -> new WrapperPlayServerPlayerInfoRemove(ALEX),
                        tapped -> one("playerInfoRemove", List.of(ALEX))))
                .flatMap(Function.identity());
    }

    private static Stream<Row> chat() {
        Component content = Component.text("hi");
        Component decorated = Component.translatable("chat.type.text", Component.text("Alex"), content);
        return Stream.of(
                sent(PacketType.Play.Server.CHAT_MESSAGE, ONLY_LEGACY,
                        version -> new WrapperPlayServerChatMessage(new ChatMessageLegacy(content, ChatTypes.SYSTEM)),
                        tapped -> one("chat", ChatPackets.SYSTEM, json(content), null)),
                sent(PacketType.Play.Server.CHAT_MESSAGE, ONLY_MIDDLE,
                        version -> new WrapperPlayServerChatMessage(new ChatMessage_v1_16(content, ChatTypes.CHAT, ALEX)),
                        tapped -> one("chat", ChatPackets.PLAYER, json(content), ALEX)),
                sent(PacketType.Play.Server.CHAT_MESSAGE, ONLY_MODERN,
                        version -> new WrapperPlayServerChatMessage(new ChatMessage_v1_19_3(ALEX, 0, null, "hi", Instant.EPOCH, 0L,
                                new LastSeenMessages.Packed(List.of()), null, FilterMask.PASS_THROUGH, fromAlex())),
                        tapped -> one("chat", ChatPackets.PLAYER, json(decorated), ALEX)),
                sent(PacketType.Play.Server.SYSTEM_CHAT_MESSAGE, ONLY_MODERN, version -> new WrapperPlayServerSystemChatMessage(false, content),
                        tapped -> one("chat", ChatPackets.SYSTEM, json(content), null)),
                sent(PacketType.Play.Server.SYSTEM_CHAT_MESSAGE, ONLY_MODERN, version -> new WrapperPlayServerSystemChatMessage(true, content),
                        tapped -> one("chat", ChatPackets.ACTION_BAR, json(content), null)),
                sent(PacketType.Play.Server.DISGUISED_CHAT, ONLY_MODERN, version -> new WrapperPlayServerDisguisedChat(content, fromAlex()),
                        tapped -> one("chat", ChatPackets.PLAYER, json(decorated), null)),
                sent(PacketType.Play.Server.ACTION_BAR, ONLY_MODERN, version -> new WrapperPlayServerActionBar(content),
                        tapped -> one("chat", ChatPackets.ACTION_BAR, json(content), null)))
                .flatMap(Function.identity());
    }

    private static Stream<Row> target() {
        return Stream.of(
                sent(PacketType.Play.Server.UPDATE_HEALTH, EVERY, version -> new WrapperPlayServerUpdateHealth(12.5F, 18, 3.5F),
                        tapped -> one("targetHealth", 12.5F, 18, 3.5F)),
                sent(PacketType.Play.Server.SET_EXPERIENCE, EVERY, version -> new WrapperPlayServerSetExperience(0.25F, 30, 1400),
                        tapped -> one("targetExperience", 0.25F, 30, 1400)),
                sent(PacketType.Play.Server.HELD_ITEM_CHANGE, EVERY, version -> new WrapperPlayServerHeldItemChange(4),
                        tapped -> one("targetSlot", 4)),
                sent(PacketType.Play.Server.UPDATE_ATTRIBUTES, EVERY, version -> maxHealth(TARGET), tapped -> one("targetAttributes", 40F, null)),
                sent(PacketType.Play.Server.UPDATE_ATTRIBUTES, EVERY, version -> maxHealth(ENTITY), tapped -> List.of()),
                sent(PacketType.Play.Server.WINDOW_ITEMS, EVERY,
                        version -> new WrapperPlayServerWindowItems(0, 0, List.of(ItemStack.EMPTY, stone()), ItemStack.EMPTY),
                        tapped -> one("targetInventory", true, List.of(new SlotItem(1, stoneOf(tapped))))),
                sent(PacketType.Play.Server.SET_SLOT, EVERY, version -> new WrapperPlayServerSetSlot(0, 0, 36, stone()),
                        tapped -> one("targetInventory", false, List.of(new SlotItem(36, stoneOf(tapped))))),
                sent(PacketType.Play.Server.SET_SLOT, ONLY_MIDDLE, version -> new WrapperPlayServerSetSlot(-2, 0, 0, stone()),
                        tapped -> one("targetInventory", false, List.of(new SlotItem(36, stoneOf(tapped))))),
                sent(PacketType.Play.Server.SET_PLAYER_INVENTORY, ONLY_MODERN, version -> new WrapperPlayServerSetPlayerInventory(40, stone()),
                        tapped -> one("targetInventory", false, List.of(new SlotItem(45, stoneOf(tapped))))),
                sent(PacketType.Play.Server.DEATH_COMBAT_EVENT, ONLY_MODERN,
                        version -> new WrapperPlayServerDeathCombatEvent(TARGET, null, Component.text("fell")),
                        tapped -> one("entityDeath", TARGET)))
                .flatMap(Function.identity());
    }

    private static Stream<Row> client() {
        return Stream.of(
                received(PacketType.Play.Client.PLAYER_POSITION, EVERY, version -> moved(1.5, 64, -2.5), tapped -> movedTo(1.5, 64, -2.5)),
                received(PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION, EVERY,
                        version -> new WrapperPlayClientPlayerFlying(true, true, true, new Location(1.5, 64, -2.5, 90F, 45F)),
                        tapped -> one("targetMove", Records.MOVE_POSITION | Records.MOVE_ROTATION, Fixed.of(1.5), Fixed.of(64), Fixed.of(-2.5),
                                90F, 45F, true)),
                received(PacketType.Play.Client.PLAYER_ROTATION, EVERY,
                        version -> new WrapperPlayClientPlayerFlying(false, true, true, new Location(0, 0, 0, 90F, 45F)),
                        tapped -> one("targetMove", Records.MOVE_ROTATION, 0, 0, 0, 90F, 45F, true)),
                received(PacketType.Play.Client.PLAYER_FLYING, EVERY,
                        version -> new WrapperPlayClientPlayerFlying(false, false, true, new Location(0, 0, 0, 0F, 0F)),
                        tapped -> stayed()),
                received(PacketType.Play.Client.TELEPORT_CONFIRM, SINCE_MIDDLE, version -> new WrapperPlayClientTeleportConfirm(1), tapped -> List.of()),
                received(PacketType.Play.Client.VEHICLE_MOVE, SINCE_MIDDLE, version -> new WrapperPlayClientVehicleMove(POSITION, 90F, 0F),
                        tapped -> List.of()),
                received(PacketType.Play.Client.HELD_ITEM_CHANGE, EVERY, version -> new WrapperPlayClientHeldItemChange(4),
                        tapped -> one("targetSlot", 4)),
                received(PacketType.Play.Client.ANIMATION, ONLY_LEGACY, version -> new WrapperPlayClientAnimation(InteractionHand.MAIN_HAND),
                        tapped -> one("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_MAIN_HAND)),
                received(PacketType.Play.Client.ANIMATION, SINCE_MIDDLE, version -> new WrapperPlayClientAnimation(InteractionHand.OFF_HAND),
                        tapped -> one("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_OFF_HAND)),
                received(PacketType.Play.Client.PUNCH, SWING_PACKETS, version -> new WrapperPlayClientPunch(),
                        tapped -> one("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_MAIN_HAND)),
                received(PacketType.Play.Client.PLAYER_DIGGING, SWING_PACKETS, version -> digging(DiggingAction.START_DIGGING), tapped -> List.of()),
                received(PacketType.Play.Client.PLAYER_DIGGING, SWING_PACKETS, version -> digging(DiggingAction.STAB),
                        tapped -> one("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_MAIN_HAND)))
                .flatMap(Function.identity());
    }

    private static Stream<Row> world() {
        return Stream.of(
                sent(PacketType.Play.Server.BLOCK_CHANGE, EVERY, version -> new WrapperPlayServerBlockChange(new Vector3i(20, 70, -5), STATE),
                        tapped -> one("blockChange", 20, 70, -5, STATE)),
                sent(PacketType.Play.Server.MULTI_BLOCK_CHANGE, EVERY,
                        version -> new WrapperPlayServerMultiBlockChange(new Vector3i(1, 4, -1), true,
                                new WrapperPlayServerMultiBlockChange.EncodedBlock[]{
                                        new WrapperPlayServerMultiBlockChange.EncodedBlock(STATE, 20, 70, -5),
                                        new WrapperPlayServerMultiBlockChange.EncodedBlock(0, 21, 71, -6)}),
                        tapped -> List.of(TappedRecording.record("blockChange", 20, 70, -5, STATE),
                                TappedRecording.record("blockChange", 21, 71, -6, 0))),
                sent(PacketType.Play.Server.JOIN_GAME, EVERY, PacketHandlersTest::joinOverworld, tapped -> List.of(
                        TappedRecording.record("worldSegment", 0, TARGET), TappedRecording.record("targetGameMode", 2), LOADED_CHUNK + " unloaded")),
                sent(PacketType.Play.Server.RESPAWN, EVERY, version -> respawn(overworld(version), WorldPackets.OVERWORLD), tapped -> List.of(
                        TappedRecording.record("worldSegment", 0, TARGET), TappedRecording.record("targetGameMode", 2), LOADED_CHUNK + " unloaded")),
                sent(PacketType.Play.Server.RESPAWN, EVERY, version -> respawn(DimensionTypes.THE_NETHER, WorldPackets.NETHER), tapped -> List.of(
                        TappedRecording.record("worldSegment", 1, TARGET), TappedRecording.record("targetGameMode", 2))),
                sent(PacketType.Play.Server.TIME_UPDATE, EVERY, version -> new WrapperPlayServerTimeUpdate(100L, 6000L),
                        tapped -> one("worldTime", 6000L)),
                sent(PacketType.Play.Server.CHANGE_GAME_STATE, EVERY,
                        version -> new WrapperPlayServerChangeGameState(WrapperPlayServerChangeGameState.Reason.BEGIN_RAINING, 0F),
                        tapped -> one("weather", 1F, 0F)),
                sent(PacketType.Play.Server.PLAYER_POSITION_AND_LOOK, EVERY, version -> teleport(1, 1.5, 0),
                        tapped -> one("targetMove", Records.MOVE_POSITION | Records.MOVE_ROTATION, Fixed.of(1.5), Fixed.of(70), Fixed.of(1.5),
                                90F, 45F, false)))
                .flatMap(Function.identity());
    }

    private static Stream<Row> chunks() {
        return Stream.of(
                raw(PacketType.Play.Server.CHUNK_DATA, EVERY, chunk(4, 5, 1), "4,5"),
                raw(PacketType.Play.Server.CHUNK_DATA, ONLY_LEGACY, chunk(3, -2, 0), LOADED_CHUNK + " unloaded"),
                raw(PacketType.Play.Server.MAP_CHUNK_BULK, ONLY_LEGACY,
                        ByteBuffer.allocate(22).put((byte) 1).put((byte) 2).putInt(4).putInt(5).putShort((short) 1)
                                .putInt(6).putInt(7).putShort((short) 1).array(), "4,5", "6,7"),
                raw(PacketType.Play.Server.UPDATE_LIGHT, SINCE_MIDDLE,
                        new byte[]{3, (byte) 0xFE, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x0F, 0, 0}, LOADED_CHUNK + " lit"),
                sent(PacketType.Play.Server.UNLOAD_CHUNK, SINCE_MIDDLE, version -> new WrapperPlayServerUnloadChunk(3, -2),
                        tapped -> List.of(LOADED_CHUNK + " unloaded")))
                .flatMap(Function.identity());
    }

    @Test
    void theBytesOfASwingOnTheWireBecomeOneSwing() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(ServerVersion.V_26_3);

        tapped.send(PacketType.Play.Server.SWING_ANIMATION, Unpooled.wrappedBuffer(new byte[]{ENTITY, 1, 1, 6}));

        assertEquals(List.of(), tapped.failures());
        assertEquals(one("entityAnimation", ENTITY, EntityPackets.ANIMATION_SWING_OFF_HAND), tapped.newRecords());
    }

    @Test
    void aStabBeforeStabsHadTheirOwnSwingIsLeftToTheAnimation() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(ServerVersion.V_26_2);

        tapped.receive(PacketType.Play.Client.PLAYER_DIGGING, digging(DiggingAction.STAB));
        assertEquals(List.of(), tapped.newRecords());

        tapped.receive(PacketType.Play.Client.ANIMATION, new WrapperPlayClientAnimation(InteractionHand.MAIN_HAND));
        assertEquals(one("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_MAIN_HAND), tapped.newRecords());
    }

    @Test
    void aSwingReadFromTheServerIsRecordedWithItsHand() {
        TappedRecording tapped = new TappedRecording(ServerVersion.V_26_3);
        tapped.recording().serverSwings(true);

        tapped.recording().serverSwing(InteractionHand.MAIN_HAND);
        assertEquals(one("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_MAIN_HAND), tapped.newRecords());

        tapped.recording().serverSwing(InteractionHand.OFF_HAND);
        assertEquals(one("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_OFF_HAND), tapped.newRecords());
    }

    @Test
    void packetsShowTheSwingsOfTheTargetOnlyWhileTheServerCannotBeRead() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(ServerVersion.V_26_3);
        List<String> fromPackets = Collections.nCopies(3,
                TappedRecording.record("entityAnimation", TARGET, EntityPackets.ANIMATION_SWING_MAIN_HAND));

        swingInEveryPacket(tapped);
        assertEquals(fromPackets, tapped.newRecords());

        tapped.recording().serverSwings(true);
        swingInEveryPacket(tapped);
        assertEquals(List.of(), tapped.newRecords());

        tapped.recording().serverSwings(false);
        swingInEveryPacket(tapped);
        assertEquals(fromPackets, tapped.newRecords());
    }

    @Test
    void otherPlayersSwingFromPacketsWhileTheServerIsRead() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(ServerVersion.V_26_3);
        tapped.recording().serverSwings(true);

        tapped.send(PacketType.Play.Server.SWING_ANIMATION, swung(InteractionHand.MAIN_HAND, ItemSwingAnimation.Type.WHACK));

        assertEquals(one("entityAnimation", ENTITY, EntityPackets.ANIMATION_SWING_MAIN_HAND), tapped.newRecords());
    }

    private static void swingInEveryPacket(TappedRecording tapped) throws PacketProcessException {
        tapped.receive(PacketType.Play.Client.PUNCH, new WrapperPlayClientPunch());
        tapped.receive(PacketType.Play.Client.PLAYER_DIGGING, digging(DiggingAction.STAB));
        tapped.send(PacketType.Play.Server.SWING_ANIMATION, new WrapperPlayServerSwingAnimation(TARGET, InteractionHand.MAIN_HAND,
                new ItemSwingAnimation(ItemSwingAnimation.Type.WHACK, 6)));
    }

    @ParameterizedTest
    @MethodSource("confirmingVersions")
    void positionsBeforeATeleportIsConfirmedAreNotRecorded(ServerVersion version) throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(version);
        tapped.send(PacketType.Play.Server.PLAYER_POSITION_AND_LOOK, teleport(7, 100.5, 0));
        tapped.newRecords();

        tapped.receive(PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION,
                new WrapperPlayClientPlayerFlying(true, true, true, new Location(1, 65, 1, -90F, 0F)));
        assertEquals(one("targetMove", Records.MOVE_ROTATION, 0, 0, 0, -90F, 0F, true), tapped.newRecords());

        tapped.send(PacketType.Play.Server.PLAYER_POSITION_AND_LOOK, teleport(8, 200.5, 0));
        tapped.receive(PacketType.Play.Client.TELEPORT_CONFIRM, new WrapperPlayClientTeleportConfirm(7));
        tapped.newRecords();
        tapped.receive(PacketType.Play.Client.PLAYER_POSITION, moved(100.5, 70, 100.5));
        assertEquals(stayed(), tapped.newRecords());

        tapped.receive(PacketType.Play.Client.TELEPORT_CONFIRM, new WrapperPlayClientTeleportConfirm(8));
        tapped.receive(PacketType.Play.Client.PLAYER_POSITION, moved(201, 70, 200.5));
        assertEquals(movedTo(201, 70, 200.5), tapped.newRecords());
    }

    static Stream<ServerVersion> confirmingVersions() {
        return SINCE_MIDDLE.stream();
    }

    @Test
    void positionsBeforeALegacyTeleportIsEchoedAreNotRecorded() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(LEGACY);
        tapped.send(PacketType.Play.Server.PLAYER_POSITION_AND_LOOK, teleport(0, 100.5, 0));
        tapped.newRecords();

        tapped.receive(PacketType.Play.Client.PLAYER_POSITION, moved(1, 65, 1));
        assertEquals(stayed(), tapped.newRecords());

        tapped.receive(PacketType.Play.Client.PLAYER_POSITION, moved(100.5, 70, 100.5));
        assertEquals(movedTo(100.5, 70, 100.5), tapped.newRecords());

        tapped.receive(PacketType.Play.Client.PLAYER_POSITION, moved(101, 70, 100.5));
        assertEquals(movedTo(101, 70, 100.5), tapped.newRecords());
    }

    @Test
    void aLegacyTeleportWithARelativePositionHoldsNothingBack() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(LEGACY);
        tapped.send(PacketType.Play.Server.PLAYER_POSITION_AND_LOOK, teleport(0, 0.5, 1));
        assertEquals(one("targetMove", Records.MOVE_POSITION | Records.MOVE_ROTATION | Records.MOVE_RELATIVE_X,
                Fixed.of(0.5), Fixed.of(70), Fixed.of(0.5), 90F, 45F, false), tapped.newRecords());

        tapped.receive(PacketType.Play.Client.PLAYER_POSITION, moved(1, 70, 0.5));

        assertEquals(movedTo(1, 70, 0.5), tapped.newRecords());
    }

    @ParameterizedTest
    @MethodSource("versions")
    void aWorldChangeEndsTheWaitForATeleport(ServerVersion version) throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(version);
        tapped.send(PacketType.Play.Server.PLAYER_POSITION_AND_LOOK, teleport(9, 100.5, 0));
        tapped.send(PacketType.Play.Server.RESPAWN, respawn(DimensionTypes.THE_NETHER, WorldPackets.NETHER));
        tapped.newRecords();

        tapped.receive(PacketType.Play.Client.PLAYER_POSITION, moved(1, 65, 1));

        assertEquals(movedTo(1, 65, 1), tapped.newRecords());
    }

    static Stream<ServerVersion> versions() {
        return EVERY.stream();
    }

    @ParameterizedTest
    @MethodSource("confirmingVersions")
    void theTerrainAroundADrivenVehicleIsKeptWhenMemoryRunsShort(ServerVersion version) throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(version);
        store(tapped, 0, 0);
        store(tapped, 20, 0);

        tapped.receive(PacketType.Play.Client.VEHICLE_MOVE, new WrapperPlayClientVehicleMove(new Vector3d(328, 65, 8), 0F, 0F));
        tapped.recording().shedTo(tapped.recording().retainedBytes() - 1);

        assertEquals(List.of("20,0"), tapped.chunks());
    }

    @Test
    void legacyMountsAndDismountsBecomePassengers() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(LEGACY);

        tapped.send(PacketType.Play.Server.ATTACH_ENTITY, new WrapperPlayServerAttachEntity(TARGET, VEHICLE, false));
        tapped.newRecords();
        tapped.send(PacketType.Play.Server.ATTACH_ENTITY, new WrapperPlayServerAttachEntity(TARGET, OTHER_VEHICLE, false));
        assertEquals(List.of(TappedRecording.record("entityPassengers", VEHICLE, new int[0]),
                TappedRecording.record("entityPassengers", OTHER_VEHICLE, new int[]{TARGET})), tapped.newRecords());

        tapped.send(PacketType.Play.Server.ATTACH_ENTITY, new WrapperPlayServerAttachEntity(TARGET, -1, false));
        assertEquals(one("entityPassengers", OTHER_VEHICLE, new int[0]), tapped.newRecords());

        tapped.send(PacketType.Play.Server.ATTACH_ENTITY, new WrapperPlayServerAttachEntity(ENTITY, TARGET, true));
        assertEquals(List.of(), tapped.newRecords());
    }

    @Test
    void aDestroyedLegacyVehicleIsNotLeftTwice() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(LEGACY);
        tapped.send(PacketType.Play.Server.ATTACH_ENTITY, new WrapperPlayServerAttachEntity(TARGET, VEHICLE, false));
        tapped.send(PacketType.Play.Server.DESTROY_ENTITIES, new WrapperPlayServerDestroyEntities(VEHICLE));
        tapped.newRecords();

        tapped.send(PacketType.Play.Server.ATTACH_ENTITY, new WrapperPlayServerAttachEntity(TARGET, -1, false));

        assertEquals(List.of(), tapped.newRecords());
    }

    private static Stream<Row> sent(PacketTypeCommon type, Set<ServerVersion> versions, Function<ServerVersion, PacketWrapper<?>> packet,
                                    Function<TappedRecording, List<String>> expected) {
        return versions.stream().map(on -> new Row(type, false, on, version -> TestPacketEvents.encoded(packet.apply(version)), expected));
    }

    private static Stream<Row> received(PacketTypeCommon type, Set<ServerVersion> versions, Function<ServerVersion, PacketWrapper<?>> packet,
                                        Function<TappedRecording, List<String>> expected) {
        return versions.stream().map(on -> new Row(type, true, on, version -> TestPacketEvents.encoded(packet.apply(version)), expected));
    }

    private static Stream<Row> raw(PacketTypeCommon type, Set<ServerVersion> versions, byte[] bytes, String... chunks) {
        return versions.stream().map(on -> new Row(type, false, on, version -> Unpooled.wrappedBuffer(bytes), tapped -> List.of(chunks)));
    }

    private static List<String> one(String name, Object... values) {
        return List.of(TappedRecording.record(name, values));
    }

    @Test
    void aLegacyRefreshIsStoredAsTheWholeChunkItIs() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(LEGACY);
        tapped.recording().expectRefresh(4, 5);
        store(tapped, 3, -2);
        tapped.recording().expectRefresh(3, -2);

        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(4, 5)));
        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(3, -2)));

        assertEquals(List.of("3,-2", "4,5"), tapped.chunks());
        for (StoredChunk chunk : stored(tapped)) assertTrue(chunk.partials().isEmpty());
    }

    @Test
    void aLegacyBlockUpdateIsNeverTakenForAWholeChunk() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(LEGACY);
        store(tapped, 3, -2);
        tapped.recording().expectRefresh(3, -2);
        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(3, -2)));

        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(3, -2)));
        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(4, 5)));

        assertEquals(List.of("3,-2"), tapped.chunks());
        assertEquals(1, stored(tapped).iterator().next().partials().size());
    }

    @Test
    void anExpectedRefreshThatNeverCameIsForgotten() {
        ExpectedRefreshes refreshes = new ExpectedRefreshes();
        refreshes.expect(1, 0);

        assertFalse(refreshes.take(1, ExpectedRefreshes.EXPIRE_MS + 1));

        refreshes.expect(1, 0);
        assertTrue(refreshes.take(1, ExpectedRefreshes.EXPIRE_MS));
        assertFalse(refreshes.take(1, 0));
    }

    @Test
    void aLegacyBlockUpdateStillWaitingToBeStoredIsNotTakenForALaterRefresh() throws PacketProcessException {
        List<Runnable> waiting = new ArrayList<>();
        TappedRecording tapped = new TappedRecording(LEGACY, waiting::add);
        store(tapped, 3, -2);
        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(3, -2)));
        tapped.recording().expectRefresh(3, -2);

        while (!waiting.isEmpty()) waiting.remove(0).run();
        assertEquals(1, stored(tapped).iterator().next().partials().size());

        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(3, -2)));
        while (!waiting.isEmpty()) waiting.remove(0).run();
        assertTrue(stored(tapped).iterator().next().partials().isEmpty());
    }

    @Test
    void aChunkThatArrivesInBulkIsNoLongerExpected() throws PacketProcessException {
        TappedRecording tapped = new TappedRecording(LEGACY);
        tapped.recording().expectRefresh(4, 5);
        tapped.send(PacketType.Play.Server.MAP_CHUNK_BULK, Unpooled.wrappedBuffer(ByteBuffer.allocate(12).put((byte) 1).put((byte) 1)
                .putInt(4).putInt(5).putShort((short) 1).array()));

        tapped.send(PacketType.Play.Server.CHUNK_DATA, Unpooled.wrappedBuffer(partialChunk(4, 5)));

        assertEquals(1, stored(tapped).iterator().next().partials().size());
    }

    private static Collection<StoredChunk> stored(TappedRecording tapped) {
        return tapped.recording().snapshot(tapped.recording().now()).getChunks().values();
    }

    private static byte[] partialChunk(int chunkX, int chunkZ) {
        byte[] chunk = chunk(chunkX, chunkZ, 1);
        chunk[8] = 0;
        return chunk;
    }

    private static void store(TappedRecording tapped, int chunkX, int chunkZ) {
        Recording recording = tapped.recording();
        recording.storeChunk(chunkX, chunkZ, RawPacket.compress(RawPacket.CHUNK_DATA, chunk(chunkX, chunkZ, 1), new DeflaterPool(1)), -1, 0,
                recording.now());
    }

    private static byte[] chunk(int chunkX, int chunkZ, int sectionMask) {
        return ByteBuffer.allocate(16).putInt(chunkX).putInt(chunkZ).put((byte) 1).putShort((short) sectionMask).array();
    }

    private static List<String> spawned(int type, UUID uuid, float yaw, float pitch, float headYaw, int data) {
        return one("entitySpawn", ENTITY, type, uuid, Fixed.of(1.5), Fixed.of(64), Fixed.of(-2.5), yaw, pitch, headYaw, data);
    }

    private static WrapperPlayServerSpawnEntity spawnArrow() {
        return new WrapperPlayServerSpawnEntity(ENTITY, Optional.of(ALEX), EntityTypes.ARROW, POSITION, 45F, 90F, -45F, 5, Optional.of(Vector3d.zero()));
    }

    private static WrapperPlayServerSpawnLivingEntity spawnZombie() {
        return new WrapperPlayServerSpawnLivingEntity(ENTITY, ALEX, EntityTypes.ZOMBIE, POSITION, 90F, 45F, -45F, Vector3d.zero(), sneaking());
    }

    private static WrapperPlayServerSpawnPlayer spawnPlayer() {
        return new WrapperPlayServerSpawnPlayer(ENTITY, ALEX, POSITION, 90F, 45F, sneaking());
    }

    private static WrapperPlayServerSpawnPainting spawnPainting() {
        return new WrapperPlayServerSpawnPainting(ENTITY, ALEX, PaintingType.KEBAB, new Vector3i(4, 65, -3),
                Direction.getByHorizontalIndex(WEST_ON_THE_WIRE));
    }

    private static List<String> painting(TappedRecording tapped, UUID uuid) {
        return one("entitySpawn", ENTITY, tapped.context().typeName(EntityTypes.PAINTING), uuid, Fixed.of(4.5), Fixed.of(65), Fixed.of(-2.5),
                90F, 0F, 90F, 0);
    }

    private static WrapperPlayServerSwingAnimation swung(InteractionHand hand, ItemSwingAnimation.Type type) {
        return new WrapperPlayServerSwingAnimation(ENTITY, hand, new ItemSwingAnimation(type, 6));
    }

    private static WrapperPlayClientPlayerDigging digging(DiggingAction action) {
        return new WrapperPlayClientPlayerDigging(action, new Vector3i(0, 0, 0), BlockFace.DOWN, 0);
    }

    private static List<EntityData<?>> sneaking() {
        return List.of(new EntityData<>(0, EntityDataTypes.BYTE, (byte) MetadataTranslator.FLAG_SNEAKING));
    }

    private static List<String> sneakingRecord() {
        return one("entityMetadata", ENTITY, MetadataValues.EMPTY.withFlags(MetadataTranslator.FLAG_SNEAKING));
    }

    private static ItemStack stone() {
        return ItemStack.builder().type(ItemTypes.STONE).amount(3).build();
    }

    private static ModelItem stoneOf(TappedRecording tapped) {
        return tapped.context().getItems().convert(stone());
    }

    private static UserProfile alex() {
        return new UserProfile(ALEX, "Alex");
    }

    private static PlayerInfoPatch alexListed() {
        return new PlayerInfoPatch(ALEX, "Alex", "", false, GameMode.CREATIVE.getId() + 1, true, 20, "");
    }

    private static ChatType.Bound fromAlex() {
        return new ChatType.Bound(ChatTypes.CHAT, Component.text("Alex"), null);
    }

    private static String json(Component component) {
        return AdventureSerializer.serializer().asJson(component);
    }

    private static WrapperPlayServerUpdateAttributes maxHealth(int entityId) {
        return new WrapperPlayServerUpdateAttributes(entityId,
                List.of(new WrapperPlayServerUpdateAttributes.Property(Attributes.MAX_HEALTH, 40, List.of())));
    }

    private static WrapperPlayClientPlayerFlying moved(double x, double y, double z) {
        return new WrapperPlayClientPlayerFlying(true, false, true, new Location(x, y, z, 0F, 0F));
    }

    private static List<String> movedTo(double x, double y, double z) {
        return one("targetMove", Records.MOVE_POSITION, Fixed.of(x), Fixed.of(y), Fixed.of(z), 0F, 0F, true);
    }

    private static List<String> stayed() {
        return one("targetMove", 0, 0, 0, 0, 0F, 0F, true);
    }

    private static WrapperPlayServerPlayerPositionAndLook teleport(int id, double horizontal, int relativeFlags) {
        return new WrapperPlayServerPlayerPositionAndLook(horizontal, 70, horizontal, 90F, 45F, (byte) relativeFlags, id, false);
    }

    private static DimensionType overworld(ServerVersion version) {
        return version.isOlderThan(ServerVersion.V_1_18) ? DimensionTypes.OVERWORLD_PRE_1_18 : DimensionTypes.OVERWORLD;
    }

    private static WrapperPlayServerJoinGame joinOverworld(ServerVersion version) {
        return new WrapperPlayServerJoinGame(TARGET, false, GameMode.CREATIVE, GameMode.SURVIVAL, List.of(WorldPackets.OVERWORLD), new NBTCompound(),
                overworld(version), Difficulty.NORMAL, WorldPackets.OVERWORLD, 0L, 20, 10, 10, false, true, false, false, null, 0);
    }

    private static WrapperPlayServerRespawn respawn(DimensionType dimension, String world) {
        return new WrapperPlayServerRespawn(dimension, world, Difficulty.NORMAL, 0L, GameMode.CREATIVE, GameMode.SURVIVAL, false, false, (byte) 0,
                null, 0);
    }
}
