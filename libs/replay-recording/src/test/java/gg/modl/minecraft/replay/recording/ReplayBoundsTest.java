package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionTypes;
import gg.modl.minecraft.replay.format.ReplayFileFormat;
import gg.modl.minecraft.replay.format.ReplayFileReader;
import gg.modl.minecraft.replay.format.ReplayFormatException;
import gg.modl.minecraft.replay.format.ReplayLimits;
import gg.modl.minecraft.replay.format.ReplayWorld;
import gg.modl.minecraft.replay.settings.ReplayNumberSetting;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayBlockState;
import gg.modl.proto.modl.v1.ReplayDimension;
import gg.modl.proto.modl.v1.ReplayDimensionChange;
import gg.modl.proto.modl.v1.ReplayEffect;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayEntityEquipmentUpdate;
import gg.modl.proto.modl.v1.ReplayEntitySnapshot;
import gg.modl.proto.modl.v1.ReplayEntitySpawn;
import gg.modl.proto.modl.v1.ReplayEquipment;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayInventorySlot;
import gg.modl.proto.modl.v1.ReplayKeyframe;
import gg.modl.proto.modl.v1.ReplayPlayerInfo;
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayTargetInventory;
import gg.modl.proto.modl.v1.ReplayTargetState;
import gg.modl.proto.modl.v1.ReplayWorldSection;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayBoundsTest {
    private static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-000000000042");
    private static final int MAX_WINDOW_SECONDS = ReplayNumberSetting.WINDOW_SECONDS.max();
    private static final long MAX_BUDGET_BYTES = ReplayNumberSetting.MEMORY_BUDGET_MB.max() * 1024L * 1024L;

    @Test
    void aCaptureOfTheLongestWindowAtTheLargestBudgetStaysWithinTheUploadLimits() throws IOException {
        long windowMs = MAX_WINDOW_SECONDS * 1000L;
        int entities = 420;
        Recording recording = recording(MAX_BUDGET_BYTES);
        TranslationContext context = context();
        int zombie = context.typeName(EntityTypes.ZOMBIE);
        for (int id = 0; id < entities; id++) {
            recording.append(RecordEncoder.entitySpawn(0, 1000 + id, zombie, null, Fixed.of(id % 20), Fixed.of(65), Fixed.of(id / 20.0),
                    0F, 0F, 0F, 0), 0);
        }
        for (long time = 50; time <= windowMs; time += 50) {
            for (int id = 0; id < entities; id++) {
                recording.append(RecordEncoder.entityMove(time, 1000 + id, 1, 0, -1, false, 0F, 0F, true), time);
            }
        }
        MemoryTarget target = new MemoryTarget();

        composer().composeWithinLimits(new ComposeRequest("bounded", "test", recording.snapshot(windowMs), windowMs, 128), target);

        Counts counts = Counts.of(target.bytes());
        assertTrue(target.bytes().length <= ReplayLimits.MAX_COMPRESSED_BYTES);
        assertTrue(counts.events <= ReplayLimits.MAX_EVENTS, counts.events + " events");
        assertTrue(counts.events > ReplayLimits.MAX_EVENTS / 4, counts.events + " events");
        assertTrue(counts.keyframes <= ReplayLimits.MAX_KEYFRAMES);
        assertTrue(counts.ended);
    }

    @Test
    void anOversizedCaptureKeepsTheNewestPartOfTheWindow() throws IOException {
        Recording recording = recording(64L * 1024 * 1024);
        recording.append(RecordEncoder.entitySpawn(0, 7, context().typeName(EntityTypes.ZOMBIE), null, 0, Fixed.of(65), 0,
                0F, 0F, 0F, 0), 0);
        for (long time = 100; time <= 60_000; time += 100) {
            recording.append(RecordEncoder.entityMove(time, 7, 1, 0, 0, false, 0F, 0F, true), time);
        }
        ReplayBounds bounds = ReplayBounds.UPLOAD.toBuilder().events(200).build();
        MemoryTarget target = new MemoryTarget();

        composer().composeWithin(new ComposeRequest("trimmed", "test", recording.snapshot(60_000), 60_000, 64), target, bounds);

        Counts counts = Counts.of(target.bytes());
        assertTrue(counts.events <= 200, counts.events + " events");
        assertTrue(counts.windowMs < 60_000 && counts.windowMs >= ReplayComposer.MIN_WINDOW_MS);
        assertTrue(target.discarded > 0);
    }

    @Test
    void moreSnapshotEntriesThanTheBoundShortenTheWindow() throws IOException {
        int bystanders = 5;
        Recording recording = recording(64L * 1024 * 1024);
        for (int id = 0; id < bystanders; id++) {
            recording.append(RecordEncoder.entitySpawn(0, 100 + id, context().typeName(EntityTypes.ZOMBIE), null, 0, Fixed.of(65), 0,
                    0F, 0F, 0F, 0), 0);
        }
        for (long time = 1_000; time <= 60_000; time += 1_000) {
            recording.append(RecordEncoder.entityMove(time, 100, 1, 0, 0, false, 0F, 0F, true), time);
        }
        int keyframesInHalfTheWindow = 4;
        int entries = keyframesInHalfTheWindow * (bystanders + 1);
        MemoryTarget target = new MemoryTarget();

        composer().composeWithin(new ComposeRequest("crowded", "test", recording.snapshot(60_000), 60_000, 64), target,
                ReplayBounds.UPLOAD.toBuilder().snapshotEntries(entries).build());

        Counts counts = Counts.of(target.bytes());
        assertEquals(30_000, counts.windowMs);
        assertEquals(keyframesInHalfTheWindow, counts.keyframes);
        assertEquals(1, target.discarded);
    }

    @Test
    void theWriterCountsTheSnapshotEntriesTheUploadScanCounts() throws IOException {
        ReplayEntitySnapshot dressed = ReplayEntitySnapshot.newBuilder().addEquipment(ReplayEquipment.getDefaultInstance())
                .addEffects(ReplayEffect.getDefaultInstance()).build();
        ReplayFrame keyframe = ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder().addEntities(dressed)
                .addPlayers(ReplayPlayerInfo.getDefaultInstance())).build();
        ReplayFrame events = ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder()
                .addEvents(ReplayEvent.newBuilder().setEntitySpawn(ReplayEntitySpawn.newBuilder().setEntity(dressed)))
                .addEvents(ReplayEvent.newBuilder().setEntityEquipment(ReplayEntityEquipmentUpdate.newBuilder()
                        .addEquipment(ReplayEquipment.getDefaultInstance())))
                .addEvents(ReplayEvent.newBuilder().setTargetInventory(ReplayTargetInventory.newBuilder()
                        .addSlots(ReplayInventorySlot.getDefaultInstance())))).build();
        int entriesOfBoth = 8;
        List<ReplayFrame> full = List.of(header(), strings(), inventory(ReplayLimits.MAX_SNAPSHOT_ENTRIES - entriesOfBoth), keyframe, events);
        ReplayBounds unbounded = ReplayBounds.UPLOAD.toBuilder().snapshotEntries(Integer.MAX_VALUE).build();

        try (BoundedReplayWriter bounded = new BoundedReplayWriter(new ByteArrayOutputStream(), ReplayBounds.UPLOAD);
             BoundedReplayWriter scanned = new BoundedReplayWriter(new ByteArrayOutputStream(), unbounded)) {
            for (ReplayFrame frame : full) {
                bounded.write(frame);
                scanned.write(frame);
            }
            ReplayTooLargeException tooLarge = assertThrows(ReplayTooLargeException.class, () -> bounded.write(inventory(1)));
            assertEquals(ReplayTooLargeException.Overflow.HISTORY, tooLarge.overflow());
            assertEquals("too many snapshot entries", assertThrows(ReplayFormatException.class, () -> scanned.write(inventory(1))).getMessage());
        }
    }

    @Test
    void aCaptureThatCannotFitEvenTheShortestWindowIsRefused() {
        Recording recording = recording(64L * 1024 * 1024);
        recording.append(RecordEncoder.entitySpawn(0, 7, context().typeName(EntityTypes.ZOMBIE), null, 0, Fixed.of(65), 0,
                0F, 0F, 0F, 0), 0);
        for (long time = 10; time <= 60_000; time += 10) {
            recording.append(RecordEncoder.entityMove(time, 7, 1, 0, 0, false, 0F, 0F, true), time);
        }
        ReplayBounds bounds = ReplayBounds.UPLOAD.toBuilder().events(10).build();

        assertThrows(ReplayTooLargeException.class, () -> composer().composeWithin(new ComposeRequest("refused", "test",
                recording.snapshot(60_000), 60_000, 64), new MemoryTarget(), bounds));
    }

    @Test
    void terrainOverflowNarrowsTheRadiusAndHistoryOverflowShortensTheWindow() {
        ComposeRequest request = new ComposeRequest("shrink", "test", recording(64L * 1024 * 1024).snapshot(0), 60_000, 128);

        ComposeRequest terrain = ReplayComposer.smaller(request, ReplayTooLargeException.Overflow.TERRAIN);
        ComposeRequest history = ReplayComposer.smaller(request, ReplayTooLargeException.Overflow.HISTORY);
        ComposeRequest size = ReplayComposer.smaller(request, ReplayTooLargeException.Overflow.SIZE);

        assertTrue(terrain != null && terrain.getRadiusBlocks() == 64 && terrain.getWindowMs() == 60_000);
        assertTrue(history != null && history.getRadiusBlocks() == 128 && history.getWindowMs() == 30_000);
        assertTrue(size != null && size.getRadiusBlocks() == 64 && size.getWindowMs() == 30_000);
        ComposeRequest smallest = request.withWindowMs(ReplayComposer.MIN_WINDOW_MS).withRadiusBlocks(ReplayComposer.MIN_RADIUS_BLOCKS);
        assertTrue(ReplayComposer.smaller(smallest, ReplayTooLargeException.Overflow.SIZE) == null);
    }

    @Test
    void aFrameOverTheFrameLimitIsTooLargeRatherThanAWriteFailure() throws IOException {
        StringBuilder huge = new StringBuilder();
        while (huge.length() <= ReplayLimits.MAX_FRAME_BYTES) huge.append("xxxxxxxxxxxxxxxx");
        ReplayFrame frame = ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder().addValues(huge.toString())).build();
        try (BoundedReplayWriter writer = new BoundedReplayWriter(new ByteArrayOutputStream(), ReplayBounds.UPLOAD)) {
            ReplayTooLargeException tooLarge = assertThrows(ReplayTooLargeException.class, () -> writer.write(frame));
            assertTrue(tooLarge.overflow() == ReplayTooLargeException.Overflow.SIZE);
        }
    }

    @Test
    void theDecodedWorldBudgetIsTerrainThatNarrowsTheRadius() throws IOException {
        ReplayWorldSection.Builder section = ReplayWorldSection.newBuilder()
                .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES, 1));
        long cost = ReplayWorld.sectionBytes(1, 0, 0, 0);
        ReplayBounds bounds = ReplayBounds.UPLOAD.toBuilder().worldBytes(cost).build();
        try (BoundedReplayWriter writer = new BoundedReplayWriter(new ByteArrayOutputStream(), bounds)) {
            writer.write(header());
            writer.write(ReplayFrame.newBuilder().setBlockPalette(ReplayBlockPalette.newBuilder()
                    .addStates(ReplayBlockState.newBuilder().setName(ReplayFileFormat.AIR_BLOCK_STATE))
                    .addStates(ReplayBlockState.newBuilder().setName("minecraft:stone"))).build());
            writer.write(ReplayFrame.newBuilder().setSection(section).build());
            ReplayTooLargeException tooLarge = assertThrows(ReplayTooLargeException.class,
                    () -> writer.write(ReplayFrame.newBuilder().setSection(section).build()));
            assertEquals(ReplayTooLargeException.Overflow.TERRAIN, tooLarge.overflow());
        }
    }

    @Test
    void aDimensionTheViewerCannotHoldIsRefusedRatherThanWritten() throws IOException {
        ReplayDimension flat = ReplayDimension.newBuilder().setHeight(ReplayLimits.SECTION_BLOCKS_PER_AXIS + 1).build();
        ReplayFrame header = ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder().setDimension(flat)).build();
        ReplayFrame change = ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().addEvents(ReplayEvent.newBuilder()
                .setDimensionChange(ReplayDimensionChange.newBuilder().setDimension(flat)))).build();
        try (BoundedReplayWriter writer = new BoundedReplayWriter(new ByteArrayOutputStream(), ReplayBounds.UPLOAD)) {
            assertThrows(ReplayFormatException.class, () -> writer.write(header));
            assertThrows(ReplayFormatException.class, () -> writer.write(change));
        }
    }

    @Test
    void aFrameTheUploadScanRefusesIsRefusedWhileItIsWritten() throws IOException {
        ReplayFrame events = ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().addEvents(ReplayEvent.getDefaultInstance())).build();
        try (BoundedReplayWriter writer = new BoundedReplayWriter(new ByteArrayOutputStream(), ReplayBounds.UPLOAD)) {
            assertEquals("missing header", assertThrows(ReplayFormatException.class, () -> writer.write(events)).getMessage());
        }
    }

    @Test
    void theEndFrameClosesTheReplayToEveryLaterFrame() throws IOException {
        try (BoundedReplayWriter writer = new BoundedReplayWriter(new ByteArrayOutputStream(), ReplayBounds.UPLOAD)) {
            writer.write(header());
            writer.end(ReplayEnd.getDefaultInstance());
            assertEquals("data after the end frame", assertThrows(ReplayFormatException.class,
                    () -> writer.write(ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder().addValues("b")).build())).getMessage());
        }
    }

    private static Recording recording(long budgetBytes) {
        TestPacketEvents.install(ServerVersion.V_1_21_11);
        Recording recording = new Recording(TARGET, "Target", RecordingCause.AUTO_RECORD, context().getPlayerType(),
                TestBudgets.share(budgetBytes), Runnable::run, () -> RadiusChunks.of(128), e -> {
            throw e;
        });
        recording.enterWorld(WorldPackets.OVERWORLD, "minecraft:overworld", -64, 384, true, DimensionTypes.OVERWORLD, 42);
        recording.append(RecordEncoder.targetMove(0, Records.MOVE_POSITION | Records.MOVE_ROTATION, Fixed.of(0.5), Fixed.of(65),
                Fixed.of(0.5), 0F, 0F, true), 0);
        return recording;
    }

    private static ReplayFrame inventory(int slots) {
        return ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder().setTarget(ReplayTargetState.newBuilder()
                .addAllInventory(Collections.nCopies(slots, ReplayInventorySlot.getDefaultInstance())))).build();
    }

    private static ReplayFrame strings() {
        return ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder().addValues("minecraft:zombie")).build();
    }

    private static ReplayFrame header() {
        return ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder().setFormatVersion(ReplayFileFormat.FORMAT_VERSION)).build();
    }

    private static TranslationContext context() {
        return new TranslationContext(ServerVersion.V_1_21_11, new NameTable());
    }

    private static ReplayComposer composer() {
        TranslationContext context = context();
        return new ReplayComposer(RecorderSettings.builder().windowSeconds(MAX_WINDOW_SECONDS).radiusBlocks(ReplayNumberSetting.RADIUS_BLOCKS.max())
                .minecraftVersion("1.21.11").dataVersion(0).serverSoftware("test")
                .recorderVersion("test").build(), ServerVersion.V_1_21_11, new NameTable(),
                context.typeName(EntityTypes.FALLING_BLOCK), new InflaterPool(1), Logger.getAnonymousLogger());
    }

    private static class MemoryTarget implements ComposeTarget {
        private ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private int discarded;

        @Override
        public OutputStream open() {
            buffer = new ByteArrayOutputStream();
            return buffer;
        }

        @Override
        public void discard() {
            discarded++;
        }

        byte[] bytes() {
            return buffer.toByteArray();
        }
    }

    private static final class Counts {
        private long events;
        private int keyframes;
        private long windowMs;
        private boolean ended;

        static Counts of(byte[] file) throws IOException {
            Counts counts = new Counts();
            try (ReplayFileReader reader = ReplayFileReader.open(new ByteArrayInputStream(file), ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
                ReplayFrame frame;
                while ((frame = reader.next()) != null) {
                    switch (frame.getFrameCase()) {
                        case HEADER -> counts.windowMs = frame.getHeader().getDurationMs();
                        case EVENTS -> counts.events += frame.getEvents().getEventsCount();
                        case KEYFRAME -> counts.keyframes++;
                        case END -> counts.ended = true;
                        default -> {
                        }
                    }
                }
            }
            return counts;
        }
    }
}
