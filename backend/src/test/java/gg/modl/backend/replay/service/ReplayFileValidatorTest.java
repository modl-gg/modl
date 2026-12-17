package gg.modl.backend.replay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.protobuf.ByteString;
import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.WireFormat;
import com.sun.management.ThreadMXBean;
import gg.modl.minecraft.replay.format.ReplayFileFormat;
import gg.modl.minecraft.replay.format.ReplayLimits;
import gg.modl.proto.modl.v1.ReplayBlockChange;
import gg.modl.proto.modl.v1.ReplayBlockEntity;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayBlockState;
import gg.modl.proto.modl.v1.ReplayEntityEffectRemove;
import gg.modl.proto.modl.v1.ReplayEntityMetadata;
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
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayTargetState;
import gg.modl.proto.modl.v1.ReplayWorldSection;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReplayFileValidatorTest {
    private static final byte[] EMPTY_EVENT = {(byte) (ReplayEventBatch.EVENTS_FIELD_NUMBER << 3 | WireFormat.WIRETYPE_LENGTH_DELIMITED), 0};

    private final ReplayFileValidator validator = new ReplayFileValidator();

    @Test
    void aCompleteVersionFiveReplayIsAccepted() throws IOException {
        assertThat(problem(ReplayFiles.minimal())).isNull();
    }

    @Test
    void aValidReplayReportsItsFormatVersion() throws IOException {
        assertThat(validator.check(new ByteArrayInputStream(ReplayFiles.minimal())).formatVersion()).isEqualTo(5);
    }

    @Test
    void anotherMagicOrVersionIsRefused() throws IOException {
        assertThat(problem(new byte[]{0x1f, (byte) 0x8b, 8, 0, 0, 0})).isEqualTo("Not a modl replay file");
        assertThat(problem(ReplayFiles.of(4, List.of(ReplayFiles.header(), ReplayFiles.end())))).isEqualTo("Unsupported replay format version 4");
    }

    @Test
    void aReplayWithoutHeaderOrEndIsRefused() throws IOException {
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.end())))).isEqualTo("missing header");
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header())))).isEqualTo("missing end frame");
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), ReplayFiles.end(), ReplayFiles.end()))))
            .isEqualTo("data after the end frame");
    }

    @Test
    void aHeaderWithAnotherVersionIsRefused() throws IOException {
        ReplayFrame header = ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder().setFormatVersion(6)).build();
        assertThat(problem(ReplayFiles.of(List.of(header, ReplayFiles.end())))).isEqualTo("header version mismatch");
    }

    @Test
    void aSectionMustHoldEveryBlock() throws IOException {
        ReplayFrame section = ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder().addStates(0)).build();
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), section, ReplayFiles.end())))).isEqualTo("malformed section");
    }

    @Test
    void aTruncatedFileIsRefused() throws IOException {
        byte[] file = ReplayFiles.minimal();
        assertThat(problem(Arrays.copyOf(file, file.length - 12))).isNotNull();
        assertThat(problem(Arrays.copyOf(file, 3))).isEqualTo("Replay file is truncated");
    }

    @ParameterizedTest
    @ValueSource(strings = {"latest", "1.21", "legacy"})
    void everyCapturedFixtureIsAccepted(String line) throws IOException {
        Path fixture = Path.of("..", "libs", "replay-format", "src", "test", "resources", "fixtures", "v5", line + ".modlreplay");
        assertThat(problem(Files.readAllBytes(fixture))).isNull();
    }

    @Test
    void aFrameOfManyEmptyEventsIsCountedWithoutAllocatingAnEventEach() throws IOException {
        int eventsPerFrame = (ReplayLimits.MAX_FRAME_BYTES - 16) / EMPTY_EVENT.length;
        int frames = (int) (ReplayLimits.MAX_EVENTS / eventsPerFrame) + 1;
        byte[] file = rawFile(frames, eventBatch(eventsPerFrame));
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();

        String problem = problem(file);

        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        assertThat(problem).isEqualTo("too many events");
        assertThat((long) eventsPerFrame * frames).isGreaterThan(ReplayLimits.MAX_EVENTS);
        assertThat(allocated).isLessThan(ReplayLimits.MAX_FRAME_BYTES);
    }

    @Test
    void everyCountedLimitIsEnforced() throws IOException {
        ReplayFrame keyframe = ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.getDefaultInstance()).build();
        ReplayFrame blockEntity = ReplayFrame.newBuilder().setBlockEntity(ReplayBlockEntity.getDefaultInstance()).build();
        ReplayFrame strings = ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder()
            .addAllValues(Collections.nCopies(ReplayLimits.MAX_STRINGS + 1, ""))).build();
        ReplayFrame palette = ReplayFrame.newBuilder().setBlockPalette(ReplayBlockPalette.newBuilder()
            .addAllStates(Collections.nCopies(ReplayLimits.MAX_BLOCK_STATES + 1, ReplayBlockState.getDefaultInstance()))).build();

        assertThat(problem(ReplayFiles.of(framed(keyframe, ReplayLimits.MAX_KEYFRAMES + 1)))).isEqualTo("too many keyframes");
        assertThat(problem(ReplayFiles.of(framed(blockEntity, ReplayLimits.MAX_BLOCK_ENTITIES + 1)))).isEqualTo("too many block entities");
        assertThat(problem(ReplayFiles.of(framed(strings, 1)))).isEqualTo("too many strings");
        assertThat(problem(ReplayFiles.of(framed(palette, 1)))).isEqualTo("too many block states");
        assertThat(problem(ReplayFiles.of(framed(keyframe, ReplayLimits.MAX_KEYFRAMES)))).isNull();
    }

    @Test
    void aFullPackedSectionIsAccepted() throws IOException {
        ReplayFrame section = ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
            .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES, 300))).build();
        ReplayFrame tooBig = ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
            .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES + 1, 1))).build();

        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), palette(301), section, ReplayFiles.end())))).isNull();
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), palette(2), tooBig, ReplayFiles.end())))).isEqualTo("malformed section");
    }

    @Test
    void sectionBlockStatesStayInsideThePaletteSeenSoFar() throws IOException {
        ReplayFrame air = sectionOfState(0);
        ReplayFrame stateFive = sectionOfState(5);

        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), air, ReplayFiles.end())))).isNull();
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), palette(6), stateFive, ReplayFiles.end())))).isNull();
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), palette(3), palette(3), stateFive, ReplayFiles.end())))).isNull();
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), palette(5), stateFive, ReplayFiles.end()))))
            .isEqualTo("block state out of range");
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), stateFive, palette(6), ReplayFiles.end()))))
            .isEqualTo("block state out of range");
    }

    @Test
    void sectionBiomesStayInsideTheStringsSeenSoFar() throws IOException {
        ReplayFrame biomeTwo = ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
            .addAllBiomes(Collections.nCopies(ReplayLimits.BIOME_CELLS, 2))).build();

        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), strings(3), biomeTwo, ReplayFiles.end())))).isNull();
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), strings(2), biomeTwo, ReplayFiles.end()))))
            .isEqualTo("string index out of range");
        assertThat(problem(ReplayFiles.of(List.of(ReplayFiles.header(), biomeTwo, strings(3), ReplayFiles.end()))))
            .isEqualTo("string index out of range");
    }

    @Test
    void keyframeReferencesStayInsideTheTablesSeenSoFar() throws IOException {
        ReplayFrame entity = keyframe(ReplayEntitySnapshot.newBuilder().setType(1)
            .setMetadata(ReplayEntityMetadata.newBuilder().setBlockState(2)));
        ReplayFrame inventory = ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder()
            .setTarget(ReplayTargetState.newBuilder().addInventory(ReplayInventorySlot.newBuilder()
                .setItem(ReplayItemStack.newBuilder().setItem(3))))).build();

        assertThat(problem(file(strings(2), palette(3), entity))).isNull();
        assertThat(problem(file(strings(1), palette(3), entity))).isEqualTo("string index out of range");
        assertThat(problem(file(strings(2), palette(2), entity))).isEqualTo("block state out of range");
        assertThat(problem(file(entity, strings(2), palette(3)))).isEqualTo("string index out of range");
        assertThat(problem(file(strings(4), inventory))).isNull();
        assertThat(problem(file(strings(3), inventory))).isEqualTo("string index out of range");
    }

    @Test
    void eventReferencesStayInsideTheTablesSeenSoFar() throws IOException {
        ReplayFrame blockChange = events(ReplayEvent.newBuilder().setBlockChange(ReplayBlockChange.newBuilder().setState(4)));
        ReplayFrame spawn = events(ReplayEvent.newBuilder().setEntitySpawn(ReplayEntitySpawn.newBuilder()
            .setEntity(ReplayEntitySnapshot.newBuilder().setType(1).addEquipment(ReplayEquipment.newBuilder()
                .setItem(ReplayItemStack.newBuilder().setItem(2))))));
        ReplayFrame effectRemove = events(ReplayEvent.newBuilder().setEntityEffectRemove(ReplayEntityEffectRemove.newBuilder().setEffect(5)));

        assertThat(problem(file(palette(5), blockChange))).isNull();
        assertThat(problem(file(palette(4), blockChange))).isEqualTo("block state out of range");
        assertThat(problem(file(blockChange, palette(5)))).isEqualTo("block state out of range");
        assertThat(problem(file(strings(3), spawn))).isNull();
        assertThat(problem(file(strings(2), spawn))).isEqualTo("string index out of range");
        assertThat(problem(file(strings(6), effectRemove))).isNull();
        assertThat(problem(file(strings(5), effectRemove))).isEqualTo("string index out of range");
    }

    @Test
    void anAbsentReferenceIsTheFirstTableEntry() throws IOException {
        ReplayFrame airChange = events(ReplayEvent.newBuilder().setBlockChange(ReplayBlockChange.getDefaultInstance()));
        ReplayFrame untypedEntity = keyframe(ReplayEntitySnapshot.newBuilder());
        ReplayFrame metadataWithoutBlockState = keyframe(ReplayEntitySnapshot.newBuilder()
            .setMetadata(ReplayEntityMetadata.newBuilder().setBaby(true)));

        assertThat(problem(file(airChange))).isEqualTo("block state out of range");
        assertThat(problem(file(palette(1), airChange))).isNull();
        assertThat(problem(file(untypedEntity))).isEqualTo("string index out of range");
        assertThat(problem(file(strings(1), untypedEntity))).isNull();
        assertThat(problem(file(strings(1), metadataWithoutBlockState))).isNull();
    }

    @Test
    void aReferenceOfAnotherWireTypeIsRefused() throws IOException {
        ByteArrayOutputStream change = new ByteArrayOutputStream();
        CodedOutputStream out = CodedOutputStream.newInstance(change);
        out.writeBytes(ReplayBlockChange.STATE_FIELD_NUMBER, ByteString.copyFrom(new byte[]{1}));
        out.flush();
        ReplayFrame frame = events(ReplayEvent.newBuilder().setBlockChange(ReplayBlockChange.parseFrom(change.toByteArray())));

        assertThat(problem(file(palette(2), frame))).isEqualTo("malformed table reference");
    }

    @Test
    void anOutOfRangeIndexIsJudgedAsTheUint32ADecoderReads() throws IOException {
        ByteArrayOutputStream field = new ByteArrayOutputStream();
        CodedOutputStream out = CodedOutputStream.newInstance(field);
        out.writeTag(ReplayWorldSection.BIOMES_FIELD_NUMBER, WireFormat.WIRETYPE_VARINT);
        out.writeUInt64NoTag(1L << 32);
        out.flush();
        byte[] wrapsToZero = field.toByteArray();
        byte[] rest = packedBiomes(ReplayLimits.BIOME_CELLS - 1);

        assertThat(problem(rawSectionFile(wrapsToZero, rest))).isNull();
    }

    @Test
    void aSectionHoldsEveryBiomeCellOrNone() throws IOException {
        assertThat(problem(sectionFile(withBiomes(ReplayLimits.BIOME_CELLS)))).isNull();
        assertThat(problem(sectionFile(withBiomes(ReplayLimits.BIOME_CELLS - 1)))).isEqualTo("malformed section biomes");
        assertThat(problem(sectionFile(withBiomes(ReplayLimits.BIOME_CELLS + 1)))).isEqualTo("malformed section biomes");
        assertThat(problem(sectionFile(withBiomes(1)))).isEqualTo("malformed section biomes");
    }

    @Test
    void biomesSplitAcrossPackedRunsAreCountedTogether() throws IOException {
        int half = ReplayLimits.BIOME_CELLS / 2;

        assertThat(problem(rawSectionFile(packedBiomes(half), packedBiomes(half)))).isNull();
        assertThat(problem(rawSectionFile(packedBiomes(half), packedBiomes(half), packedBiomes(1)))).isEqualTo("malformed section biomes");
        assertThat(problem(rawSectionFile(packedBiomes(half), unpackedBiome()))).isEqualTo("malformed section biomes");
    }

    @Test
    void aSectionLightArrayCoversEveryBlockOrIsAbsent() throws IOException {
        byte[] whole = new byte[ReplayLimits.SECTION_LIGHT_BYTES];
        byte[] shorter = new byte[ReplayLimits.SECTION_LIGHT_BYTES - 1];
        byte[] longer = new byte[ReplayLimits.SECTION_LIGHT_BYTES + 1];

        assertThat(problem(sectionFile(ReplayWorldSection.newBuilder().setSkyLight(ByteString.copyFrom(whole))
            .setBlockLight(ByteString.copyFrom(whole))))).isNull();
        assertThat(problem(sectionFile(ReplayWorldSection.newBuilder().setSkyLight(ByteString.copyFrom(shorter)))))
            .isEqualTo("malformed section light");
        assertThat(problem(sectionFile(ReplayWorldSection.newBuilder().setBlockLight(ByteString.copyFrom(longer)))))
            .isEqualTo("malformed section light");
    }

    @Test
    void aSectionLightArrayOfAnotherWireTypeIsRefused() throws IOException {
        ByteArrayOutputStream section = new ByteArrayOutputStream();
        CodedOutputStream out = CodedOutputStream.newInstance(section);
        out.writeUInt32(ReplayWorldSection.SKY_LIGHT_FIELD_NUMBER, 1);
        out.flush();

        assertThat(problem(rawSectionFile(section.toByteArray()))).isEqualTo("malformed section light");
    }

    @Test
    void aReadFailureOfTheSourceIsNotAFormatProblem() {
        byte[] file = ReplayFiles.minimal();
        InputStream failing = new SequenceInputStream(new ByteArrayInputStream(file, 0, 8), new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("connection reset");
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                throw new IOException("connection reset");
            }
        });

        assertThatThrownBy(() -> validator.check(failing)).isInstanceOf(IOException.class).hasMessage("connection reset");
    }

    private static ReplayWorldSection.Builder withBiomes(int cells) {
        return ReplayWorldSection.newBuilder().addAllBiomes(Collections.nCopies(cells, 0));
    }

    private static byte[] file(ReplayFrame... frames) {
        List<ReplayFrame> all = new ArrayList<>();
        all.add(ReplayFiles.header());
        all.addAll(Arrays.asList(frames));
        all.add(ReplayFiles.end());
        return ReplayFiles.of(all);
    }

    private static ReplayFrame keyframe(ReplayEntitySnapshot.Builder entity) {
        return ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder().addEntities(entity)).build();
    }

    private static ReplayFrame events(ReplayEvent.Builder event) {
        return ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().addEvents(event)).build();
    }

    private static byte[] sectionFile(ReplayWorldSection.Builder section) {
        return ReplayFiles.of(List.of(ReplayFiles.header(), strings(1), ReplayFrame.newBuilder().setSection(section).build(), ReplayFiles.end()));
    }

    private static ReplayFrame sectionOfState(int state) {
        return ReplayFrame.newBuilder().setSection(ReplayWorldSection.newBuilder()
            .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES, state))).build();
    }

    private static ReplayFrame palette(int states) {
        return ReplayFrame.newBuilder().setBlockPalette(ReplayBlockPalette.newBuilder()
            .addAllStates(Collections.nCopies(states, ReplayBlockState.getDefaultInstance()))).build();
    }

    private static ReplayFrame strings(int values) {
        return ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder().addAllValues(Collections.nCopies(values, "b"))).build();
    }

    private static byte[] packedBiomes(int cells) throws IOException {
        ByteArrayOutputStream field = new ByteArrayOutputStream();
        CodedOutputStream out = CodedOutputStream.newInstance(field);
        out.writeTag(ReplayWorldSection.BIOMES_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED);
        out.writeUInt32NoTag(cells);
        for (int cell = 0; cell < cells; cell++) {
            out.writeUInt32NoTag(0);
        }
        out.flush();
        return field.toByteArray();
    }

    private static byte[] unpackedBiome() throws IOException {
        ByteArrayOutputStream field = new ByteArrayOutputStream();
        CodedOutputStream out = CodedOutputStream.newInstance(field);
        out.writeUInt32(ReplayWorldSection.BIOMES_FIELD_NUMBER, 0);
        out.flush();
        return field.toByteArray();
    }

    private static byte[] rawSectionFile(byte[]... fields) throws IOException {
        ByteArrayOutputStream section = new ByteArrayOutputStream();
        for (byte[] field : fields) {
            section.write(field);
        }
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(ReplayFileFormat.magic());
        file.write(ReplayFileFormat.versionBytes());
        try (GZIPOutputStream gzip = new GZIPOutputStream(file)) {
            ReplayFiles.header().writeDelimitedTo(gzip);
            strings(1).writeDelimitedTo(gzip);
            CodedOutputStream frame = CodedOutputStream.newInstance(gzip);
            frame.writeUInt32NoTag(CodedOutputStream.computeTagSize(ReplayFrame.SECTION_FIELD_NUMBER)
                + CodedOutputStream.computeUInt32SizeNoTag(section.size()) + section.size());
            frame.writeTag(ReplayFrame.SECTION_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED);
            frame.writeUInt32NoTag(section.size());
            frame.writeRawBytes(section.toByteArray());
            frame.flush();
            ReplayFiles.end().writeDelimitedTo(gzip);
        }
        return file.toByteArray();
    }

    private static List<ReplayFrame> framed(ReplayFrame frame, int copies) {
        List<ReplayFrame> frames = new ArrayList<>();
        frames.add(ReplayFiles.header());
        frames.addAll(Collections.nCopies(copies, frame));
        frames.add(ReplayFiles.end());
        return frames;
    }

    private static byte[] eventBatch(int events) {
        ByteArrayOutputStream batch = new ByteArrayOutputStream();
        for (int index = 0; index < events; index++) {
            batch.writeBytes(EMPTY_EVENT);
        }
        return batch.toByteArray();
    }

    private static byte[] rawFile(int eventFrames, byte[] batch) throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(ReplayFileFormat.magic());
        file.write(ReplayFileFormat.versionBytes());
        try (GZIPOutputStream gzip = new GZIPOutputStream(file)) {
            ReplayFiles.header().writeDelimitedTo(gzip);
            CodedOutputStream frame = CodedOutputStream.newInstance(gzip);
            int body = CodedOutputStream.computeTagSize(ReplayFrame.EVENTS_FIELD_NUMBER) + CodedOutputStream.computeUInt32SizeNoTag(batch.length)
                + batch.length;
            for (int index = 0; index < eventFrames; index++) {
                frame.writeUInt32NoTag(body);
                frame.writeTag(ReplayFrame.EVENTS_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED);
                frame.writeUInt32NoTag(batch.length);
                frame.writeRawBytes(batch);
            }
            frame.flush();
            ReplayFiles.end().writeDelimitedTo(gzip);
        }
        return file.toByteArray();
    }

    private String problem(byte[] file) throws IOException {
        return validator.check(new ByteArrayInputStream(file)).problem();
    }
}
