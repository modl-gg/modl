package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.exception.PacketProcessException;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.world.Difficulty;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionTypes;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerJoinGame;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTimeUpdate;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketTapTest {
    private static final ServerVersion VERSION = ServerVersion.V_1_8_8;
    private static final long BUDGET_BYTES = 8L * 1024 * 1024;
    private static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-000000000042");
    private static final GameMode JOIN_MODE = GameMode.ADVENTURE;

    @TempDir
    Path output;

    private ReplayRecorder recorder;
    private PacketTap tap;

    @BeforeEach
    void create() {
        recorder = ReplayRecorderTest.recorder(VERSION, BUDGET_BYTES, new TestOutput(output));
        tap = recorder.tap();
    }

    @AfterEach
    void close() {
        recorder.close();
    }

    @Test
    void aJoinGameOnTheConnectionTheRecordingIsBoundToPlacesTheTargetInItsWorld() throws PacketProcessException {
        User player = user(openChannel());
        Recording recording = recorder.joining(player);
        assertNotNull(recording);

        joinGame(player, 42);

        WorldModel journaled = journaled(recording);
        assertEquals(0, journaled.getSegment());
        assertEquals(42, journaled.getTargetEntityId());
        assertEquals(JOIN_MODE.getId() + 1, journaled.getTarget().getGameMode());
        assertTrue(recording.hardcore());
        assertTrue(recording.claimedBy(player.getChannel()));
    }

    @Test
    void aJoinGameStartsTheRecordingOfAJoiningPlayerAndIsItsFirstRecord() throws PacketProcessException {
        User player = user(openChannel());

        joinGame(player, 42);

        assertTrue(recorder.isRecording(TARGET));
        Recording recording = recorder.joining(player);
        assertNotNull(recording);
        assertEquals(42, journaled(recording).getTargetEntityId());
    }

    @Test
    void aJoinGameOnANewConnectionRebindsTheRecordingAndIsRecorded() throws PacketProcessException {
        User older = user(openChannel());
        User newer = user(openChannel());
        Recording recording = recorder.joining(older);
        assertNotNull(recording);
        joinGame(older, 42);

        joinGame(newer, 43);

        WorldModel journaled = journaled(recording);
        assertEquals(0, journaled.getSegment());
        assertEquals(43, journaled.getTargetEntityId());
        assertTrue(recording.claimedBy(newer.getChannel()));
        assertFalse(recording.claimedBy(older.getChannel()));
    }

    @Test
    void aPacketOnAConnectionTheRecordingIsNotClaimedByIsNotJournaled() throws PacketProcessException {
        User older = user(openChannel());
        User newer = user(openChannel());
        Recording recording = recorder.joining(older);
        assertNotNull(recording);
        joinGame(older, 42);
        joinGame(newer, 43);

        timeUpdate(older, 6000L);

        assertEquals(-1L, journaled(recording).getTimeOfDay());
        timeUpdate(newer, 18000L);
        assertEquals(18000L, journaled(recording).getTimeOfDay());
    }

    @Test
    void aJoinGameOnAClosedConnectionNeverClaimsARecordingNoConnectionHasClaimed() throws PacketProcessException {
        EmbeddedChannel closed = openChannel();
        closed.close().syncUninterruptibly();
        User live = user(openChannel());
        assertTrue(recorder.start(live.getUUID(), live.getName()));

        joinGame(user(closed), 43);
        joinGame(live, 42);

        Recording recording = recorder.joining(live);
        assertNotNull(recording);
        assertEquals(42, journaled(recording).getTargetEntityId());
        assertTrue(recording.claimedBy(live.getChannel()));
    }

    @Test
    void aJoinGameOnAClosedConnectionLeavesTheRecordingOnItsLiveConnection() throws PacketProcessException {
        User live = user(openChannel());
        Recording recording = recorder.joining(live);
        assertNotNull(recording);
        joinGame(live, 42);
        EmbeddedChannel closed = openChannel();
        closed.close().syncUninterruptibly();

        joinGame(user(closed), 43);

        assertEquals(42, journaled(recording).getTargetEntityId());
        assertTrue(recording.claimedBy(live.getChannel()));
    }

    @Test
    void aJoinGameOfAPlayerWhoIsNotRecordedRecordsNothing() {
        recorder.recordEveryPlayer(false);

        assertDoesNotThrow(() -> joinGame(user(openChannel()), 42));

        assertFalse(recorder.isRecording(TARGET));
        assertEquals(0, recorder.activeRecordings());
    }

    @Test
    void aJoinGameOnAClosedConnectionStartsNoRecording() {
        EmbeddedChannel closed = openChannel();
        closed.close().syncUninterruptibly();

        assertDoesNotThrow(() -> joinGame(user(closed), 42));

        assertFalse(recorder.isRecording(TARGET));
        assertEquals(0, recorder.activeRecordings());
    }

    private void joinGame(User player, int entityId) throws PacketProcessException {
        send(player, PacketType.Play.Server.JOIN_GAME, new WrapperPlayServerJoinGame(entityId, true, JOIN_MODE, null,
                Collections.<String>emptyList(), new NBTCompound(), DimensionTypes.OVERWORLD, Difficulty.NORMAL, "world", 0L, 20, 10, 10,
                false, true, false, false, null, null));
    }

    private void timeUpdate(User player, long timeOfDay) throws PacketProcessException {
        send(player, PacketType.Play.Server.TIME_UPDATE, new WrapperPlayServerTimeUpdate(100L, timeOfDay));
    }

    private void send(User player, PacketTypeCommon type, PacketWrapper<?> packet) throws PacketProcessException {
        Object buffer = TestPacketEvents.encoded(packet);
        try {
            tap.onPacketSend(TestPacketEvents.sent(type, VERSION, player, buffer));
        } finally {
            ByteBufHelper.release(buffer);
        }
    }

    private static WorldModel journaled(Recording recording) {
        RecordingSnapshot snapshot = recording.snapshot(recording.now());
        WorldModel model = snapshot.getBaseline();
        for (JournalBlock block : snapshot.getBlocks()) block.replay(model);
        return model;
    }

    private static EmbeddedChannel openChannel() {
        return new EmbeddedChannel(new ChannelInboundHandlerAdapter());
    }

    private static User user(EmbeddedChannel channel) {
        return new User(channel, ConnectionState.PLAY, VERSION.toClientVersion(), new UserProfile(TARGET, "Joiner"));
    }
}
