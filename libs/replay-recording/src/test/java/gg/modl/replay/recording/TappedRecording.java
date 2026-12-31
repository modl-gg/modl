package gg.modl.replay.recording;

import com.github.retrooper.packetevents.exception.PacketProcessException;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import gg.modl.evidence.budget.EvidenceShare;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

final class TappedRecording {
    static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-000000000042");
    static final int TARGET_ENTITY = 42;

    private final ServerVersion version;
    private final TranslationContext context;
    private final Recording recording;
    private final PacketHandlers handlers = new PacketHandlers();
    private final ChatPackets chat = new ChatPackets();
    private final PacketTap tap;
    private final User user;
    private final List<String> failures = new ArrayList<>();
    private int recordsSeen;

    TappedRecording(ServerVersion version) {
        this(version, Runnable::run);
    }

    TappedRecording(ServerVersion version, Executor pool) {
        TestPacketEvents.install(version);
        this.version = version;
        this.context = new TranslationContext(version, new NameTable());
        EvidenceShare budget = TestBudgets.share(64L * 1024 * 1024);
        this.recording = new Recording(TARGET, "Target", RecordingCause.AUTO_RECORD, context.getPlayerType(), budget, pool,
                () -> RadiusChunks.of(64), e -> {
            throw e;
        });
        boolean deepWorld = version.isNewerThanOrEquals(ServerVersion.V_1_18);
        recording.enterWorld(WorldPackets.OVERWORLD, WorldPackets.OVERWORLD, deepWorld ? -64 : 0, deepWorld ? 384 : 256, true, null, TARGET_ENTITY);
        DecodeFailures decodeFailures = new DecodeFailures(failureLogger());
        ChunkIngest chunks = new ChunkIngest(decodeFailures, budget, new DeflaterPool(1),
                version.isNewerThanOrEquals(ServerVersion.V_1_9) && version.isOlderThan(ServerVersion.V_1_17));
        new EntityPackets(context).register(handlers);
        new WorldPackets(context, chunks).register(handlers);
        new TargetPackets(context).register(handlers);
        new PlayerInfoPackets().register(handlers);
        chat.register(handlers);
        this.tap = new PacketTap(Collections.singletonMap(TARGET, recording), handlers, decodeFailures, (uuid, channel) -> { },
                joining -> recording);
        this.user = new User(new EmbeddedChannel(new ChannelInboundHandlerAdapter()), ConnectionState.PLAY, version.toClientVersion(),
                new UserProfile(TARGET, "Target"));
        this.recordsSeen = records(recording).size();
    }

    TranslationContext context() {
        return context;
    }

    Recording recording() {
        return recording;
    }

    ChatPackets chat() {
        return chat;
    }

    PacketHandlers handlers() {
        return handlers;
    }

    List<String> failures() {
        return failures;
    }

    TappedRecording send(PacketTypeCommon type, PacketWrapper<?> packet) throws PacketProcessException {
        return send(type, TestPacketEvents.encoded(packet));
    }

    TappedRecording send(PacketTypeCommon type, Object buffer) throws PacketProcessException {
        try {
            tap.onPacketSend(TestPacketEvents.sent(type, version, user, buffer));
        } finally {
            ByteBufHelper.release(buffer);
        }
        return this;
    }

    TappedRecording receive(PacketTypeCommon type, PacketWrapper<?> packet) throws PacketProcessException {
        return receive(type, TestPacketEvents.encoded(packet));
    }

    TappedRecording receive(PacketTypeCommon type, Object buffer) throws PacketProcessException {
        try {
            tap.onPacketReceive(TestPacketEvents.received(type, version, user, buffer));
        } finally {
            ByteBufHelper.release(buffer);
        }
        return this;
    }

    List<String> newRecords() {
        List<String> all = records(recording);
        List<String> added = new ArrayList<>(all.subList(recordsSeen, all.size()));
        recordsSeen = all.size();
        return added;
    }

    List<String> chunks() {
        List<String> chunks = new ArrayList<>();
        for (Map.Entry<Long, StoredChunk> entry : recording.snapshot(recording.now()).getChunks().entrySet()) {
            StoredChunk chunk = entry.getValue();
            chunks.add(BlockPositions.chunkX(entry.getKey()) + "," + BlockPositions.chunkZ(entry.getKey())
                    + (chunk.unloadedAt() >= 0 ? " unloaded" : "") + (chunk.lightUpdates().isEmpty() ? "" : " lit"));
        }
        Collections.sort(chunks);
        return chunks;
    }

    static List<String> records(Recording recording) {
        List<String> records = new ArrayList<>();
        RecordVisitor visitor = (RecordVisitor) Proxy.newProxyInstance(RecordVisitor.class.getClassLoader(), new Class<?>[]{RecordVisitor.class},
                (proxy, method, arguments) -> {
                    records.add(record(method.getName(), Arrays.copyOfRange(arguments, 1, arguments.length)));
                    return null;
                });
        for (JournalBlock block : recording.snapshot(recording.now()).getBlocks()) block.replay(visitor);
        return records;
    }

    static String record(String name, Object... values) {
        return name + Arrays.deepToString(values);
    }

    private Logger failureLogger() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.FINE);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                failures.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }
}
