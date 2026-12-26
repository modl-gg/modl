package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import gg.modl.minecraft.replay.format.ReplayFileFormat;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ColumnHistoryTest {
    private static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-000000000042");
    private static final ServerVersion VERSION = ServerVersion.V_1_8_8;
    private static final int CHUNKS = 3;
    private static final int FULL_COLUMN_MASK = 0x03FF;
    private static final int TOUCHED_SECTION_MASK = 1 << 2;
    private static final int LEGACY_STONE = 1 << 4;
    private static final int LEGACY_DIRT = 3 << 4;
    private static final long WINDOW_MS = 60_000L;
    private static final int RADIUS_BLOCKS = 64;
    private static final DeflaterPool DEFLATERS = new DeflaterPool(1);

    @Test
    void onlyTheSectionsThatPartialChunksTouchAreKeptForTheWholeCompose() throws IOException {
        Composition composition = composition();

        long written = composition.writeSections();

        assertEquals((long) CHUNKS * Integer.bitCount(FULL_COLUMN_MASK), written);
        assertEquals(CHUNKS, composition.history.trackedSections());
        assertEquals(CHUNKS, composition.history.retainedSections());
    }

    @Test
    void moreTouchedSectionsThanTheBoundAsksForAShorterAndNarrowerReplay() throws IOException {
        ColumnHistory history = composition().history;

        assertDoesNotThrow(() -> history.requireWithin(ReplayBounds.UPLOAD.toBuilder().partialSections(CHUNKS).build()));
        ReplayTooLargeException tooLarge = assertThrows(ReplayTooLargeException.class,
                () -> history.requireWithin(ReplayBounds.UPLOAD.toBuilder().partialSections(CHUNKS - 1).build()));
        assertSame(ReplayTooLargeException.Overflow.SIZE, tooLarge.overflow());
    }

    @Test
    void theBlocksAChunkSentAgainChangesCountAgainstTheEvents() throws IOException {
        Composition composition = composition((recording, time) -> {
            storeChunk(recording, 0, LEGACY_STONE, time);
            storeChunk(recording, 0, LEGACY_DIRT, time + 1_000);
        });
        long changedBlocks = Integer.bitCount(FULL_COLUMN_MASK);

        assertEquals(changedBlocks, composition.writeSections());

        ColumnHistory history = composition.history;
        assertDoesNotThrow(() -> history.requireWithin(ReplayBounds.UPLOAD.toBuilder().events(changedBlocks).build()));
        ReplayTooLargeException tooLarge = assertThrows(ReplayTooLargeException.class,
                () -> history.requireWithin(ReplayBounds.UPLOAD.toBuilder().events(changedBlocks - 1).build()));
        assertSame(ReplayTooLargeException.Overflow.HISTORY, tooLarge.overflow());
    }

    @Test
    void aChunkSentAgainThatCannotBeDecodedLeavesTheEarlierTerrain() throws IOException {
        Composition composition = composition((recording, time) -> {
            storeChunk(recording, 0, LEGACY_STONE, time);
            byte[] cutOff = Arrays.copyOf(legacyChunk(0, true, FULL_COLUMN_MASK, LEGACY_DIRT), 100);
            recording.storeChunk(0, 0, RawPacket.compress(RawPacket.LEGACY_CHUNK, cutOff, DEFLATERS), -1, 0, time + 1_000);
        });

        assertEquals(Integer.bitCount(FULL_COLUMN_MASK), composition.writeSections());

        assertDoesNotThrow(() -> composition.history.requireWithin(ReplayBounds.UPLOAD.toBuilder().events(0).build()));
    }

    private static Composition composition() {
        return composition((recording, time) -> {
            for (int chunkX = 0; chunkX < CHUNKS; chunkX++) {
                storeChunk(recording, chunkX, LEGACY_STONE, time);
                recording.storePartial(chunkX, 0, RawPacket.compress(RawPacket.LEGACY_CHUNK,
                        legacyChunk(chunkX, false, TOUCHED_SECTION_MASK, LEGACY_DIRT), DEFLATERS), 0, time + 1_000);
            }
        });
    }

    private static void storeChunk(Recording recording, int chunkX, int state, long time) {
        recording.storeChunk(chunkX, 0, RawPacket.compress(RawPacket.LEGACY_CHUNK, legacyChunk(chunkX, true, FULL_COLUMN_MASK, state), DEFLATERS),
                -1, 0, time);
    }

    private static Composition composition(Terrain terrain) {
        TestPacketEvents.install(VERSION);
        NameTable names = new NameTable();
        TranslationContext context = new TranslationContext(VERSION, names);
        Recording recording = new Recording(TARGET, "Target", RecordingCause.AUTO_RECORD, context.getPlayerType(),
                TestBudgets.share(64L * 1024 * 1024), Runnable::run, () -> RadiusChunks.of(RADIUS_BLOCKS), e -> { throw e; });
        recording.enterWorld(WorldPackets.OVERWORLD, "world", 0, 256, true, null, 42);
        long time = recording.now();
        recording.append(RecordEncoder.targetMove(time, Records.MOVE_POSITION | Records.MOVE_ROTATION, Fixed.of(0.5), Fixed.of(65),
                Fixed.of(0.5), 0F, 0F, true), time);
        terrain.store(recording, time);
        return new Composition(recording.snapshot(time + 2_000), names);
    }

    private static byte[] legacyChunk(int chunkX, boolean groundUp, int mask, int state) {
        int sections = Integer.bitCount(mask);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (int i = 0; i < sections; i++) {
            byte[] blocks = new byte[8192];
            blocks[0] = (byte) (state & 0xFF);
            blocks[1] = (byte) (state >> 8);
            body.write(blocks, 0, blocks.length);
        }
        for (int i = 0; i < sections; i++) body.write(new byte[2048], 0, 2048);
        for (int i = 0; i < sections; i++) body.write(new byte[2048], 0, 2048);
        if (groundUp) body.write(new byte[256], 0, 256);
        byte[] data = body.toByteArray();
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        writeInt(packet, chunkX);
        writeInt(packet, 0);
        packet.write(groundUp ? 1 : 0);
        packet.write(mask >> 8);
        packet.write(mask);
        int size = data.length;
        while ((size & ~0x7F) != 0) {
            packet.write((size & 0x7F) | 0x80);
            size >>>= 7;
        }
        packet.write(size);
        packet.write(data, 0, data.length);
        return packet.toByteArray();
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value >>> 24);
        out.write(value >>> 16);
        out.write(value >>> 8);
        out.write(value);
    }

    private interface Terrain {
        void store(Recording recording, long time);
    }

    private static final class Composition {
        private final NameTable names;
        private final ColumnHistory history;
        private final SectionWriter sections;

        private Composition(RecordingSnapshot snapshot, NameTable names) {
            this.names = names;
            long windowStart = Math.max(0L, snapshot.getCaptureTime() - WINDOW_MS);
            PathTracker path = new PathTracker(snapshot.getBaseline().copy(), windowStart,
                    ColumnHistory.resendTimes(snapshot.getChunks(), windowStart));
            for (JournalBlock block : snapshot.getBlocks()) block.replay(path);
            Map<Integer, WorldSegment> segments = new HashMap<>();
            for (WorldSegment segment : snapshot.getSegments()) segments.put(segment.getId(), segment);
            Logger logger = Logger.getAnonymousLogger();
            this.history = new ColumnHistory(new StoredPacketDecoder(VERSION, new InflaterPool(1)), path, windowStart, logger);
            this.sections = new SectionWriter(snapshot.getChunks(), segments, path, history,
                    new BiomeNames(VERSION.toClientVersion(), snapshot.getRegistries()), RADIUS_BLOCKS, logger);
        }

        private long writeSections() throws IOException {
            try (BoundedReplayWriter writer = new BoundedReplayWriter(new ByteArrayOutputStream(), ReplayBounds.UPLOAD)) {
                writer.write(ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder().setFormatVersion(ReplayFileFormat.FORMAT_VERSION)).build());
                sections.write(writer, new FileTables(names, new BlockStateNames(VERSION.toClientVersion())));
            }
            return sections.sectionCount();
        }
    }
}
