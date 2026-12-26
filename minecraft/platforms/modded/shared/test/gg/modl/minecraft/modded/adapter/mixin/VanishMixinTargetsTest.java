package gg.modl.minecraft.modded.adapter.mixin;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.commands.ListPlayersCommand;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.StartAttacking;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.TripWireBlock;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanishMixinTargetsTest {
    private static final String IGNORES_TRIGGERS = "isIgnoringBlockTriggers()Z";
    private static final String SEEN_AS_ENEMY = "canBeSeenAsEnemy()Z";
    private static final String CAN_ATTACK = "canAttack(L" + TargetBytecode.internalName(LivingEntity.class) + ";)Z";
    private static final String PLAYER_LIST = TargetBytecode.internalName(PlayerList.class);
    private static final String BROADCAST = "broadcastAll(L" + TargetBytecode.internalName(Packet.class) + ";)V";

    @Test
    void pressurePlatesAndTripwiresAskTheEntityWhetherItSetsThemOff() throws IOException {
        assertTrue(declares(Entity.class, IGNORES_TRIGGERS));
        assertTrue(TargetBytecode.refersTo(TargetBytecode.internalName(BasePressurePlateBlock.class), IGNORES_TRIGGERS));
        assertTrue(TargetBytecode.refersTo(TargetBytecode.internalName(TripWireBlock.class), IGNORES_TRIGGERS));
    }

    @Test
    void aMobAsksTheTargetBeforeItAttacks() throws IOException {
        assertTrue(declares(LivingEntity.class, SEEN_AS_ENEMY));
        assertTrue(TargetBytecode.refersTo(TargetBytecode.internalName(StartAttacking.class), CAN_ATTACK));
        assertTrue(callsOf(LivingEntity.class, CAN_ATTACK).stream().anyMatch(call -> call.endsWith(";" + SEEN_AS_ENEMY)));
        assertTrue(callsOf(Player.class, SEEN_AS_ENEMY).stream().anyMatch(call -> call.endsWith(";" + SEEN_AS_ENEMY)));
    }

    @Test
    void theWardenDecidesItsTargetsItself() throws IOException {
        assertTrue(declares(Warden.class, "canTargetEntity(L" + TargetBytecode.internalName(Entity.class) + ";)Z"));
    }

    @Test
    void theListCommandReadsTheOnlinePlayersOnce() throws IOException {
        List<String> calls = TargetBytecode.callsIn(TargetBytecode.internalName(ListPlayersCommand.class), "format");

        assertEquals(1, calls.stream().filter((PLAYER_LIST + ";getPlayers()Ljava/util/List;")::equals).count(), calls.toString());
    }

    @Test
    void arrivalLatencyAndGameModeAreBroadcastThroughThePlayerList() throws IOException {
        assertTrue(TargetBytecode.callsIn(PLAYER_LIST, "tick").contains(PLAYER_LIST + ";" + BROADCAST));
        assertTrue(TargetBytecode.callsIn(PLAYER_LIST, "placeNewPlayer").contains(PLAYER_LIST + ";" + BROADCAST));
        assertTrue(TargetBytecode.refersTo(TargetBytecode.internalName(ServerPlayerGameMode.class), BROADCAST));
    }

    @Test
    void aPlayerInfoUpdateKeepsItsEntriesInOneList() throws ReflectiveOperationException {
        assertEquals(List.class, ClientboundPlayerInfoUpdatePacket.class.getDeclaredField("entries").getType());
    }

    private static boolean declares(Class<?> type, String method) throws IOException {
        return TargetBytecode.callsByMethod(TargetBytecode.internalName(type)).containsKey(method);
    }

    private static List<String> callsOf(Class<?> type, String method) throws IOException {
        List<String> calls = TargetBytecode.callsByMethod(TargetBytecode.internalName(type)).get(method);
        return calls == null ? List.of() : calls;
    }
}
