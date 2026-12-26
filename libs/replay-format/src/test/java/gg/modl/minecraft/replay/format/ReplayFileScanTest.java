package gg.modl.minecraft.replay.format;

import com.google.protobuf.ByteString;
import com.google.protobuf.WireFormat;
import com.sun.management.ThreadMXBean;
import gg.modl.proto.modl.v1.ReplayBlockChange;
import gg.modl.proto.modl.v1.ReplayBlockEntity;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayBlockState;
import gg.modl.proto.modl.v1.ReplayDimension;
import gg.modl.proto.modl.v1.ReplayDimensionChange;
import gg.modl.proto.modl.v1.ReplayEffect;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayEntityEffectRemove;
import gg.modl.proto.modl.v1.ReplayEntityEquipmentUpdate;
import gg.modl.proto.modl.v1.ReplayEntityMetadata;
import gg.modl.proto.modl.v1.ReplayEntityMetadataUpdate;
import gg.modl.proto.modl.v1.ReplayEntitySnapshot;
import gg.modl.proto.modl.v1.ReplayEntitySpawn;
import gg.modl.proto.modl.v1.ReplayEquipment;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayInventorySlot;
import gg.modl.proto.modl.v1.ReplayItemStack;
import gg.modl.proto.modl.v1.ReplayKeyframe;
import gg.modl.proto.modl.v1.ReplayPlayerInfo;
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayTargetInventory;
import gg.modl.proto.modl.v1.ReplayTargetState;
import gg.modl.proto.modl.v1.ReplayWorldSection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static gg.modl.minecraft.replay.format.ReplayTestFiles.concat;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.end;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.fields;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.file;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.framed;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.frames;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.header;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.palette;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.problem;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.rawFile;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.rawFrame;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.scanned;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.streamed;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.strings;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.withVersion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayFileScanTest {
    private static final byte[] EMPTY_EVENT = {(byte) (ReplayEventBatch.EVENTS_FIELD_NUMBER << 3 | WireFormat.WIRETYPE_LENGTH_DELIMITED), 0};

    @Test
    void aCompleteVersionFiveReplayIsAccepted() throws IOException {
        assertNull(problem(file()));
    }

    @Test
    void anotherMagicOrVersionIsRefused() throws IOException {
        assertEquals("Not a modl replay file", problem(new byte[]{0x1f, (byte) 0x8b, 8, 0, 0, 0}));
        assertEquals("Unsupported replay format version 4", problem(withVersion(4, List.of(header(), end()))));
    }

    @Test
    void aReplayWithoutHeaderOrEndIsRefused() throws IOException {
        assertEquals("missing header", problem(frames(List.of(end()))));
        assertEquals("missing end frame", problem(frames(List.of(header()))));
        assertEquals("data after the end frame", problem(frames(List.of(header(), end(), end()))));
    }

    @Test
    void aHeaderWithAnotherVersionIsRefused() throws IOException {
        ReplayFrame other = ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder().setFormatVersion(6)).build();
        assertEquals("header version mismatch", problem(frames(List.of(other, end()))));
    }

    @Test
    void aTruncatedFileIsRefused() throws IOException {
        byte[] whole = file();
        assertNotNull(problem(Arrays.copyOf(whole, whole.length - 12)));
        assertEquals("Replay file is truncated", problem(Arrays.copyOf(whole, 3)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"latest", "1.21", "legacy"})
    void everyCapturedFixtureIsAccepted(String line) throws IOException {
        try (InputStream fixture = ReplayFileScanTest.class.getResourceAsStream("/fixtures/v5/" + line + ".modlreplay")) {
            assertNotNull(fixture, line);
            assertNull(problem(fixture.readAllBytes()));
        }
    }

    @Test
    void aFrameOfManyEmptyEventsIsCountedWithoutAllocatingAnEventEach() throws IOException {
        int eventsPerFrame = (ReplayLimits.MAX_FRAME_BYTES - 16) / EMPTY_EVENT.length;
        int frameCount = (int) (ReplayLimits.MAX_EVENTS / eventsPerFrame) + 1;
        byte[] batch = new byte[eventsPerFrame * EMPTY_EVENT.length];
        for (int index = 0; index < eventsPerFrame; index++) {
            System.arraycopy(EMPTY_EVENT, 0, batch, index * EMPTY_EVENT.length, EMPTY_EVENT.length);
        }
        byte[] replay = rawFile(Collections.nCopies(frameCount, rawFrame(ReplayFrame.EVENTS_FIELD_NUMBER, batch)));
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();

        String problem = scanned(replay);

        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        assertEquals("too many events", problem);
        assertTrue((long) eventsPerFrame * frameCount > ReplayLimits.MAX_EVENTS);
        assertTrue(allocated < ReplayLimits.MAX_FRAME_BYTES, allocated + " bytes allocated");
    }

    @Test
    void everyCountedLimitIsEnforced() throws IOException {
        ReplayFrame keyframe = ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.getDefaultInstance()).build();
        ReplayFrame blockEntity = ReplayFrame.newBuilder().setBlockEntity(ReplayBlockEntity.getDefaultInstance()).build();
        ReplayFrame manyStrings = ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder()
                .addAllValues(Collections.nCopies(ReplayLimits.MAX_STRINGS + 1, ""))).build();

        assertEquals("too many keyframes", problem(frames(framed(keyframe, ReplayLimits.MAX_KEYFRAMES + 1))));
        assertEquals("too many block entities", problem(frames(framed(blockEntity, ReplayLimits.MAX_BLOCK_ENTITIES + 1))));
        assertEquals("too many strings", problem(frames(framed(manyStrings, 1))));
        assertEquals("too many block states", problem(frames(framed(palette(ReplayLimits.MAX_BLOCK_STATES + 1), 1))));
        assertNull(problem(frames(framed(keyframe, ReplayLimits.MAX_KEYFRAMES))));
    }

    @Test
    void blockEntitiesInsideEventsCountTowardTheSameLimit() throws IOException {
        ReplayFrame blockEntity = ReplayFrame.newBuilder().setBlockEntity(ReplayBlockEntity.getDefaultInstance()).build();
        List<ReplayFrame> frames = framed(blockEntity, ReplayLimits.MAX_BLOCK_ENTITIES);
        frames.add(frames.size() - 1, events(ReplayEvent.newBuilder().setBlockEntity(ReplayBlockEntity.getDefaultInstance())));

        assertNull(problem(frames(framed(blockEntity, ReplayLimits.MAX_BLOCK_ENTITIES))));
        assertEquals("too many block entities", problem(frames(frames)));
    }

    @Test
    void snapshotEntriesAreCountedAcrossKeyframesAndEvents() throws IOException {
        ReplayEquipment equipment = ReplayEquipment.getDefaultInstance();
        List<ReplayFrame> singleEntries = List.of(
                ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder().addPlayers(ReplayPlayerInfo.getDefaultInstance())).build(),
                keyframe(ReplayEntitySnapshot.newBuilder()),
                inventory(1),
                spawn(ReplayEntitySnapshot.newBuilder().addEquipment(equipment)),
                spawn(ReplayEntitySnapshot.newBuilder().addEffects(ReplayEffect.getDefaultInstance())),
                events(ReplayEvent.newBuilder().setEntityEquipment(ReplayEntityEquipmentUpdate.newBuilder().addEquipment(equipment))),
                events(ReplayEvent.newBuilder().setTargetInventory(ReplayTargetInventory.newBuilder().addSlots(ReplayInventorySlot.getDefaultInstance()))));
        ReplayFrame oneLeft = inventory(ReplayLimits.MAX_SNAPSHOT_ENTRIES - 1);

        for (ReplayFrame entry : singleEntries) {
            assertNull(problem(file(strings(1), oneLeft, entry)), entry::toString);
            assertEquals("too many snapshot entries", problem(file(strings(1), oneLeft, entry, entry)), entry::toString);
        }
    }

    @Test
    void aFieldThatNoLongerExistsIsReadAsAnUnknownField() {
        int removedEndField = 5;
        byte[] end = rawFrame(ReplayFrame.END_FIELD_NUMBER, fields(out -> out.writeBool(removedEndField, true)));

        assertNull(streamed(List.of(header().toByteArray(), end)));
    }

    @Test
    void metadataWithFieldsThatNoLongerExistIsAccepted() throws IOException {
        int removedSkinParts = 9;
        int removedLeftHanded = 10;
        byte[] metadata = fields(out -> {
            out.writeUInt32(removedSkinParts, 127);
            out.writeBool(removedLeftHanded, true);
        });
        byte[] update = fields(out -> out.writeByteArray(ReplayEntityMetadataUpdate.METADATA_FIELD_NUMBER, metadata));
        byte[] event = fields(out -> out.writeByteArray(ReplayEvent.ENTITY_METADATA_FIELD_NUMBER, update));
        byte[] events = rawFrame(ReplayFrame.EVENTS_FIELD_NUMBER, fields(out -> out.writeByteArray(ReplayEventBatch.EVENTS_FIELD_NUMBER, event)));

        assertNull(problem(rawFile(List.of(events))));
    }

    @Test
    void aFullPackedSectionIsAccepted() throws IOException {
        ReplayFrame section = ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
                .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES, 300))).build();
        ReplayFrame tooBig = ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
                .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES + 1, 1))).build();

        assertNull(problem(file(palette(301), section)));
        assertEquals("malformed section", problem(file(palette(2), tooBig)));
        assertEquals("malformed section", problem(file(ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder().addStates(0)).build())));
    }

    @Test
    void sectionBlockStatesStayInsideThePaletteSeenSoFar() throws IOException {
        ReplayFrame stateFive = sectionOfState(5);

        assertNull(problem(file(sectionOfState(0))));
        assertNull(problem(file(palette(6), stateFive)));
        assertNull(problem(file(palette(3), palette(3), stateFive)));
        assertEquals("block state out of range", problem(file(palette(5), stateFive)));
        assertEquals("block state out of range", problem(file(stateFive, palette(6))));
    }

    @Test
    void sectionBiomesStayInsideTheStringsSeenSoFar() throws IOException {
        ReplayFrame biomeTwo = ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
                .addAllBiomes(Collections.nCopies(ReplayLimits.BIOME_CELLS, 2))).build();

        assertNull(problem(file(strings(3), biomeTwo)));
        assertEquals("string index out of range", problem(file(strings(2), biomeTwo)));
        assertEquals("string index out of range", problem(file(biomeTwo, strings(3))));
    }

    @Test
    void aSectionHoldsEveryBiomeCellOrNone() throws IOException {
        assertNull(problem(sectionFile(withBiomes(ReplayLimits.BIOME_CELLS))));
        assertEquals("malformed section biomes", problem(sectionFile(withBiomes(ReplayLimits.BIOME_CELLS - 1))));
        assertEquals("malformed section biomes", problem(sectionFile(withBiomes(ReplayLimits.BIOME_CELLS + 1))));
        assertEquals("malformed section biomes", problem(sectionFile(withBiomes(1))));
    }

    @Test
    void biomesSplitAcrossPackedRunsAreCountedTogether() throws IOException {
        int half = ReplayLimits.BIOME_CELLS / 2;

        assertNull(problem(rawSectionFile(packedBiomes(half), packedBiomes(half))));
        assertEquals("malformed section biomes", problem(rawSectionFile(packedBiomes(half), packedBiomes(half), packedBiomes(1))));
        assertEquals("malformed section biomes", problem(rawSectionFile(packedBiomes(half), unpackedBiome())));
    }

    @Test
    void anOutOfRangeIndexIsJudgedAsTheUint32ADecoderReads() throws IOException {
        byte[] wrapsToZero = fields(out -> {
            out.writeTag(ReplayWorldSection.BIOMES_FIELD_NUMBER, WireFormat.WIRETYPE_VARINT);
            out.writeUInt64NoTag(1L << 32);
        });

        assertNull(problem(rawSectionFile(wrapsToZero, packedBiomes(ReplayLimits.BIOME_CELLS - 1))));
    }

    @Test
    void aSectionLightArrayCoversEveryBlockOrIsAbsent() throws IOException {
        ByteString whole = ByteString.copyFrom(new byte[ReplayLimits.SECTION_LIGHT_BYTES]);
        ByteString shorter = ByteString.copyFrom(new byte[ReplayLimits.SECTION_LIGHT_BYTES - 1]);
        ByteString longer = ByteString.copyFrom(new byte[ReplayLimits.SECTION_LIGHT_BYTES + 1]);

        assertNull(problem(sectionFile(ReplayWorldSection.newBuilder().setSkyLight(whole).setBlockLight(whole))));
        assertEquals("malformed section light", problem(sectionFile(ReplayWorldSection.newBuilder().setSkyLight(shorter))));
        assertEquals("malformed section light", problem(sectionFile(ReplayWorldSection.newBuilder().setBlockLight(longer))));
        assertEquals("malformed section light", problem(rawSectionFile(fields(out -> out.writeUInt32(ReplayWorldSection.SKY_LIGHT_FIELD_NUMBER, 1)))));
    }

    @Test
    void sectionsStayInsideTheWorld() throws IOException {
        int xz = ReplayLimits.MAX_SECTION_XZ;
        int y = ReplayLimits.MAX_SECTION_Y;

        assertNull(problem(sectionFile(ReplayWorldSection.newBuilder().setX(xz).setY(-y).setZ(-xz))));
        assertEquals("section outside the world", problem(sectionFile(ReplayWorldSection.newBuilder().setX(xz + 1))));
        assertEquals("section outside the world", problem(sectionFile(ReplayWorldSection.newBuilder().setZ(-xz - 1))));
        assertEquals("section outside the world", problem(sectionFile(ReplayWorldSection.newBuilder().setY(y + 1))));
        assertEquals("section outside the world", problem(sectionFile(ReplayWorldSection.newBuilder().setY(Integer.MIN_VALUE))));
    }

    @Test
    void blocksStayInsideTheWorld() throws IOException {
        int lastX = ReplayLimits.MAX_SECTION_XZ * ReplayLimits.SECTION_BLOCKS_PER_AXIS + ReplayLimits.SECTION_BLOCKS_PER_AXIS - 1;
        int firstX = -ReplayLimits.MAX_SECTION_XZ * ReplayLimits.SECTION_BLOCKS_PER_AXIS;
        int firstY = -ReplayLimits.MAX_SECTION_Y * ReplayLimits.SECTION_BLOCKS_PER_AXIS;

        assertNull(problem(file(blockEntity(ReplayBlockEntity.newBuilder().setX(lastX).setY(firstY)))));
        assertEquals("block outside the world", problem(file(blockEntity(ReplayBlockEntity.newBuilder().setX(lastX + 1)))));
        assertEquals("block outside the world", problem(file(blockEntity(ReplayBlockEntity.newBuilder().setY(firstY - 1)))));
        assertEquals("block outside the world", problem(file(events(ReplayEvent.newBuilder()
                .setBlockEntity(ReplayBlockEntity.newBuilder().setZ(Integer.MAX_VALUE))))));
        assertNull(problem(file(palette(1), blockChange(ReplayBlockChange.newBuilder().setZ(firstX)))));
        assertEquals("block outside the world", problem(file(palette(1), blockChange(ReplayBlockChange.newBuilder().setZ(firstX - 1)))));
    }

    @Test
    void aDimensionHasAWholeNumberOfSectionsUpToTheLimit() throws IOException {
        assertNull(problem(file(dimensionChange(ReplayLimits.MAX_DIMENSION_HEIGHT))));
        assertNull(problem(file(dimensionChange(ReplayLimits.SECTION_BLOCKS_PER_AXIS))));
        assertEquals("invalid dimension height", problem(file(dimensionChange(0))));
        assertEquals("invalid dimension height", problem(file(dimensionChange(ReplayLimits.MAX_DIMENSION_HEIGHT + ReplayLimits.SECTION_BLOCKS_PER_AXIS))));
        assertEquals("invalid dimension height", problem(file(dimensionChange(ReplayLimits.SECTION_BLOCKS_PER_AXIS + 1))));
        assertEquals("invalid dimension height", problem(file(dimensionChange(-ReplayLimits.SECTION_BLOCKS_PER_AXIS))));
        assertNull(problem(file(events(ReplayEvent.newBuilder().setDimensionChange(ReplayDimensionChange.getDefaultInstance())))));
    }

    @Test
    void theHeaderDimensionFollowsTheSameRule() throws IOException {
        ReplayFrame flat = ReplayFrame.newBuilder().setHeader(header().getHeader().toBuilder()
                .setDimension(ReplayDimension.newBuilder().setMinY(-64))).build();
        ReplayFrame tall = ReplayFrame.newBuilder().setHeader(header().getHeader().toBuilder()
                .setDimension(ReplayDimension.newBuilder().setHeight(384))).build();

        assertEquals("invalid dimension height", problem(frames(List.of(flat, end()))));
        assertNull(problem(frames(List.of(tall, end()))));
    }

    @Test
    void eventBatchesStartNoEarlierThanThePreviousBatchEnded() throws IOException {
        ReplayFrame first = batch(100, 20, 30);

        assertNull(problem(file(first, batch(150))));
        assertNull(problem(file(first, batch(150), batch(150))));
        assertEquals("event batches out of order", problem(file(first, batch(149))));
        assertEquals("event batches out of order", problem(file(batch(150), batch(149))));
        assertNull(problem(file(batch(100), batch(-1), batch(-1))));
        assertEquals("event batches out of order", problem(file(batch(-1, 1), batch(-1))));
    }

    @Test
    void thePaletteStartsWithAir() throws IOException {
        ReplayFrame stone = paletteOf("minecraft:stone");

        assertNull(problem(file(paletteOf("air"))));
        assertNull(problem(file(paletteOf(ReplayFileFormat.AIR_BLOCK_STATE), stone)));
        assertEquals("the block palette does not start with air", problem(file(stone)));
        assertEquals("the block palette does not start with air", problem(file(paletteOf(""))));
        assertEquals("the block palette does not start with air", problem(file(paletteOf("minecraft:minecraft:air"))));
        assertNull(problem(file(ReplayFrame.newBuilder().setBlockPalette(ReplayBlockPalette.getDefaultInstance()).build(), paletteOf("air"))));
    }

    @Test
    void keyframeReferencesStayInsideTheTablesSeenSoFar() throws IOException {
        ReplayFrame entity = keyframe(ReplayEntitySnapshot.newBuilder().setType(1)
                .setMetadata(ReplayEntityMetadata.newBuilder().setBlockState(2)));
        ReplayFrame inventory = ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder()
                .setTarget(ReplayTargetState.newBuilder().addInventory(ReplayInventorySlot.newBuilder()
                        .setItem(ReplayItemStack.newBuilder().setItem(3))))).build();

        assertNull(problem(file(strings(2), palette(3), entity)));
        assertEquals("string index out of range", problem(file(strings(1), palette(3), entity)));
        assertEquals("block state out of range", problem(file(strings(2), palette(2), entity)));
        assertEquals("string index out of range", problem(file(entity, strings(2), palette(3))));
        assertNull(problem(file(strings(4), inventory)));
        assertEquals("string index out of range", problem(file(strings(3), inventory)));
    }

    @Test
    void eventReferencesStayInsideTheTablesSeenSoFar() throws IOException {
        ReplayFrame change = blockChange(ReplayBlockChange.newBuilder().setState(4));
        ReplayFrame spawn = events(ReplayEvent.newBuilder().setEntitySpawn(ReplayEntitySpawn.newBuilder()
                .setEntity(ReplayEntitySnapshot.newBuilder().setType(1).addEquipment(ReplayEquipment.newBuilder()
                        .setItem(ReplayItemStack.newBuilder().setItem(2))))));
        ReplayFrame effectRemove = events(ReplayEvent.newBuilder().setEntityEffectRemove(ReplayEntityEffectRemove.newBuilder().setEffect(5)));

        assertNull(problem(file(palette(5), change)));
        assertEquals("block state out of range", problem(file(palette(4), change)));
        assertEquals("block state out of range", problem(file(change, palette(5))));
        assertNull(problem(file(strings(3), spawn)));
        assertEquals("string index out of range", problem(file(strings(2), spawn)));
        assertNull(problem(file(strings(6), effectRemove)));
        assertEquals("string index out of range", problem(file(strings(5), effectRemove)));
    }

    @Test
    void anAbsentReferenceIsTheFirstTableEntry() throws IOException {
        ReplayFrame airChange = blockChange(ReplayBlockChange.newBuilder());
        ReplayFrame untypedEntity = keyframe(ReplayEntitySnapshot.newBuilder());
        ReplayFrame metadataWithoutBlockState = keyframe(ReplayEntitySnapshot.newBuilder()
                .setMetadata(ReplayEntityMetadata.newBuilder().setBaby(true)));

        assertEquals("block state out of range", problem(file(airChange)));
        assertNull(problem(file(palette(1), airChange)));
        assertEquals("string index out of range", problem(file(untypedEntity)));
        assertNull(problem(file(strings(1), untypedEntity)));
        assertNull(problem(file(strings(1), metadataWithoutBlockState)));
    }

    @Test
    void aKnownFieldOfAnotherWireTypeIsRefused() throws IOException {
        byte[] change = fields(out -> out.writeBytes(ReplayBlockChange.STATE_FIELD_NUMBER, ByteString.copyFrom(new byte[]{1})));
        byte[] event = fields(out -> out.writeByteArray(ReplayEvent.BLOCK_CHANGE_FIELD_NUMBER, change));
        byte[] batch = fields(out -> out.writeByteArray(ReplayEventBatch.EVENTS_FIELD_NUMBER, event));
        byte[] end = fields(out -> out.writeByteArray(ReplayEnd.DURATION_MS_FIELD_NUMBER, new byte[]{1}));

        assertEquals("malformed field", problem(rawFile(List.of(palette(2).toByteArray(), rawFrame(ReplayFrame.EVENTS_FIELD_NUMBER, batch)))));
        assertEquals("malformed field", problem(rawFile(List.of(rawFrame(ReplayFrame.KEYFRAME_FIELD_NUMBER,
                fields(out -> out.writeFixed32(ReplayKeyframe.TIME_MS_FIELD_NUMBER, 1)))))));
        assertEquals("malformed field", problem(rawFile(List.of(rawFrame(ReplayFrame.END_FIELD_NUMBER, end)))));
    }

    @Test
    void groupsAreRefusedEvenInUnknownFields() throws IOException {
        int unknown = 99;
        byte[] group = concat(ReplayTestFiles.startGroup(unknown), ReplayTestFiles.tag(unknown, WireFormat.WIRETYPE_END_GROUP));
        byte[] strayEnd = ReplayTestFiles.tag(unknown, WireFormat.WIRETYPE_END_GROUP);

        assertNull(problem(rawFile(List.of(rawFrame(ReplayFrame.KEYFRAME_FIELD_NUMBER, fields(out -> out.writeUInt32(unknown, 7)))))));
        assertEquals("malformed field", problem(rawFile(List.of(rawFrame(ReplayFrame.KEYFRAME_FIELD_NUMBER, group)))));
        assertEquals("malformed field", problem(rawFile(List.of(rawFrame(ReplayFrame.KEYFRAME_FIELD_NUMBER, strayEnd)))));
    }

    @Test
    void textMustBeUtf8() throws IOException {
        byte[] invalid = {(byte) 0xC3, (byte) 0x28};
        byte[] strings = fields(out -> out.writeByteArray(ReplayStringTable.VALUES_FIELD_NUMBER, invalid));
        byte[] chat = fields(out -> out.writeByteArray(ReplayEvent.CHAT_FIELD_NUMBER,
                fields(inner -> inner.writeByteArray(2, invalid))));

        assertEquals("invalid text", problem(rawFile(List.of(rawFrame(ReplayFrame.STRINGS_FIELD_NUMBER, strings)))));
        assertEquals("invalid text", problem(rawFile(List.of(rawFrame(ReplayFrame.EVENTS_FIELD_NUMBER,
                fields(out -> out.writeByteArray(ReplayEventBatch.EVENTS_FIELD_NUMBER, chat)))))));
        assertEquals("invalid text", problem(rawFile(List.of(rawFrame(ReplayFrame.BLOCK_PALETTE_FIELD_NUMBER,
                fields(out -> out.writeByteArray(ReplayBlockPalette.STATES_FIELD_NUMBER,
                        fields(inner -> inner.writeByteArray(ReplayBlockState.NAME_FIELD_NUMBER, invalid)))))))));
    }

    private static ReplayFrame keyframe(ReplayEntitySnapshot.Builder entity) {
        return ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder().addEntities(entity)).build();
    }

    private static ReplayFrame inventory(int slots) {
        return ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder().setTarget(ReplayTargetState.newBuilder()
                .addAllInventory(Collections.nCopies(slots, ReplayInventorySlot.getDefaultInstance())))).build();
    }

    private static ReplayFrame spawn(ReplayEntitySnapshot.Builder entity) {
        return events(ReplayEvent.newBuilder().setEntitySpawn(ReplayEntitySpawn.newBuilder().setEntity(entity)));
    }

    private static ReplayFrame events(ReplayEvent.Builder event) {
        return ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().addEvents(event)).build();
    }

    private static ReplayFrame batch(int startMs, int... deltas) {
        ReplayEventBatch.Builder batch = ReplayEventBatch.newBuilder().setStartMs(startMs);
        for (int delta : deltas) batch.addEvents(ReplayEvent.newBuilder().setDeltaMs(delta));
        return ReplayFrame.newBuilder().setEvents(batch).build();
    }

    private static ReplayFrame blockChange(ReplayBlockChange.Builder change) {
        return events(ReplayEvent.newBuilder().setBlockChange(change));
    }

    private static ReplayFrame blockEntity(ReplayBlockEntity.Builder entity) {
        return ReplayFrame.newBuilder().setBlockEntity(entity).build();
    }

    private static ReplayFrame dimensionChange(int height) {
        return events(ReplayEvent.newBuilder().setDimensionChange(ReplayDimensionChange.newBuilder()
                .setDimension(ReplayDimension.newBuilder().setHeight(height))));
    }

    private static ReplayFrame paletteOf(String firstName) {
        return ReplayFrame.newBuilder().setBlockPalette(ReplayBlockPalette.newBuilder()
                .addStates(ReplayBlockState.newBuilder().setName(firstName))).build();
    }

    private static ReplayWorldSection.Builder withBiomes(int cells) {
        return ReplayWorldSection.newBuilder().addAllBiomes(Collections.nCopies(cells, 0));
    }

    private static byte[] sectionFile(ReplayWorldSection.Builder section) {
        return file(strings(1), ReplayFrame.newBuilder().setSection(section).build());
    }

    private static ReplayFrame sectionOfState(int state) {
        return ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
                .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES, state))).build();
    }

    private static byte[] packedBiomes(int cells) {
        return fields(out -> {
            out.writeTag(ReplayWorldSection.BIOMES_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED);
            out.writeUInt32NoTag(cells);
            for (int cell = 0; cell < cells; cell++) out.writeUInt32NoTag(0);
        });
    }

    private static byte[] unpackedBiome() {
        return fields(out -> out.writeUInt32(ReplayWorldSection.BIOMES_FIELD_NUMBER, 0));
    }

    private static byte[] rawSectionFile(byte[]... sectionFields) {
        return rawFile(List.of(strings(1).toByteArray(), rawFrame(ReplayFrame.SECTION_FIELD_NUMBER, concat(sectionFields))));
    }
}
