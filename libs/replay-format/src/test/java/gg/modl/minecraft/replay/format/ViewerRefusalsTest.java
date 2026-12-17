package gg.modl.minecraft.replay.format;

import com.google.protobuf.ByteString;
import com.google.protobuf.WireFormat;
import gg.modl.proto.modl.v1.ReplayBlockChange;
import gg.modl.proto.modl.v1.ReplayBlockEntity;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayBlockState;
import gg.modl.proto.modl.v1.ReplayDimension;
import gg.modl.proto.modl.v1.ReplayEntitySnapshot;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayKeyframe;
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayWorldSection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import static gg.modl.minecraft.replay.format.ReplayTestFiles.concat;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.end;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.fields;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.file;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.framed;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.frames;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.header;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.palette;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.prefixed;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.problem;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.rawFile;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.rawFrame;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.strings;
import static gg.modl.minecraft.replay.format.ReplayTestFiles.withVersion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ViewerRefusalsTest {
    private static final String FIXTURE = "viewer-refusals.txt";
    private static final String TRUNCATED = "Replay file is truncated";
    private static final String VERSION_FOUR = "Unsupported replay format version 4";
    private static final String MALFORMED_FIELD = "malformed field";
    private static final String STRING_RANGE = "string index out of range";
    private static final String BLOCK_STATE_RANGE = "block state out of range";
    private static final String BLOCK_OUTSIDE = "block outside the world";
    private static final String TOO_MANY_BLOCK_ENTITIES = "too many block entities";

    static Stream<Arguments> refusals() {
        return Stream.of(
                refusal("replay file is too short", TRUNCATED, () -> ReplayFileFormat.magic()),
                refusal("not a modl replay", "Not a modl replay file", () -> "NOPE\0\5".getBytes(StandardCharsets.US_ASCII)),
                refusal("unsupported replay format", "Unsupported replay format version 6", () -> withVersion(6, List.of(header(), end()))),
                refusal("replay file is too large", "Replay exceeds the compressed size limit of " + ReplayLimits.MAX_COMPRESSED_BYTES + " bytes",
                        ViewerRefusalsTest::incompressible),
                refusal("replay data is not valid gzip", "Replay file is not gzip compressed", () -> prefixed(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10})),
                refusal("replay is too large", "Replay exceeds the uncompressed size limit of " + ReplayLimits.MAX_UNCOMPRESSED_BYTES + " bytes",
                        ViewerRefusalsTest::inflated),
                refusal("truncated frame length", TRUNCATED, () -> gzipped(concat(delimited(header()), new byte[]{(byte) 0x80}))),
                refusal("frame length too large", "Replay frame length 1 is out of range",
                        () -> gzipped(concat(delimited(header()), new byte[]{(byte) 0x81, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0}))),
                refusal("truncated frame", TRUNCATED, () -> gzipped(concat(delimited(header()), new byte[]{10, 0x12, 0x05}))),
                refusal("truncated frame", TRUNCATED, () -> {
                    byte[] whole = file();
                    return Arrays.copyOf(whole, whole.length - 12);
                }),
                refusal("truncated frame", "Replay frame length " + (ReplayLimits.MAX_FRAME_BYTES + 1) + " is out of range",
                        () -> gzipped(concat(delimited(header()), fields(out -> out.writeUInt32NoTag(ReplayLimits.MAX_FRAME_BYTES + 1))))),
                refusal("the first frame is not a header", "missing header", () -> frames(List.of(end()))),
                refusal("duplicate header", "second header", () -> frames(List.of(header(), header(), end()))),
                refusal("missing header", "empty replay", () -> gzipped(new byte[0])),
                refusal("malformed frame", "invalid text", () -> rawFile(List.of(rawFrame(ReplayFrame.STRINGS_FIELD_NUMBER,
                        fields(out -> out.writeByteArray(ReplayStringTable.VALUES_FIELD_NUMBER, new byte[]{(byte) 0xC3, 0x28})))))),
                refusal("malformed frame", MALFORMED_FIELD, () -> rawFile(List.of(rawFrame(ReplayFrame.KEYFRAME_FIELD_NUMBER,
                        fields(out -> out.writeFixed32(ReplayKeyframe.TIME_MS_FIELD_NUMBER, 1)))))),
                refusal("malformed frame", MALFORMED_FIELD, () -> rawFile(List.of(rawFrame(ReplayFrame.KEYFRAME_FIELD_NUMBER,
                        ReplayTestFiles.tag(99, WireFormat.WIRETYPE_END_GROUP))))),
                refusal("string table too large", "too many strings", () -> frames(framed(ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder()
                        .addAllValues(Collections.nCopies(ReplayLimits.MAX_STRINGS + 1, ""))).build(), 1))),
                refusal("string index out of range", STRING_RANGE, () -> file(strings(1), keyframeOfType(1))),
                refusal("block palette too large", "too many block states", () -> file(palette(ReplayLimits.MAX_BLOCK_STATES + 1))),
                refusal("the block palette does not start with air", "the block palette does not start with air",
                        () -> file(ReplayFrame.newBuilder().setBlockPalette(ReplayBlockPalette.newBuilder()
                                .addStates(ReplayBlockState.newBuilder().setName("minecraft:stone"))).build())),
                refusal("block state out of range", BLOCK_STATE_RANGE, () -> file(palette(1), section(ReplayWorldSection.newBuilder()
                        .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES, 1))))),
                refusal("block state out of range", BLOCK_STATE_RANGE, () -> file(palette(1), events(ReplayEvent.newBuilder()
                        .setBlockChange(ReplayBlockChange.newBuilder().setState(1))))),
                refusal("invalid dimension height", "invalid dimension height", () -> frames(List.of(ReplayFrame.newBuilder()
                        .setHeader(header().getHeader().toBuilder().setDimension(ReplayDimension.newBuilder().setHeight(100))).build(), end()))),
                refusal("section without every block state", "malformed section", () -> file(section(ReplayWorldSection.newBuilder().addStates(0)))),
                refusal("section outside the world", "section outside the world",
                        () -> file(section(ReplayWorldSection.newBuilder().setY(ReplayLimits.MAX_SECTION_Y + 1)))),
                refusal("too many sections", "too many sections", () -> frames(framed(section(ReplayWorldSection.newBuilder()), ReplayLimits.MAX_SECTIONS + 1))),
                refusal("biome index out of range", STRING_RANGE, () -> file(strings(1), section(ReplayWorldSection.newBuilder()
                        .addAllBiomes(Collections.nCopies(ReplayLimits.BIOME_CELLS, 1))))),
                refusal("world sections too large", "world sections too large", ViewerRefusalsTest::heavyWorld),
                refusal("too many block entities", TOO_MANY_BLOCK_ENTITIES,
                        () -> frames(framed(ReplayFrame.newBuilder().setBlockEntity(ReplayBlockEntity.getDefaultInstance()).build(), ReplayLimits.MAX_BLOCK_ENTITIES + 1))),
                refusal("too many block entities", TOO_MANY_BLOCK_ENTITIES,
                        () -> frames(framed(events(ReplayEvent.newBuilder().setBlockEntity(ReplayBlockEntity.getDefaultInstance())), ReplayLimits.MAX_BLOCK_ENTITIES + 1))),
                refusal("block outside the world", BLOCK_OUTSIDE, () -> file(ReplayFrame.newBuilder()
                        .setBlockEntity(ReplayBlockEntity.newBuilder().setY(Integer.MIN_VALUE)).build())),
                refusal("block outside the world", BLOCK_OUTSIDE, () -> file(palette(1), events(ReplayEvent.newBuilder()
                        .setBlockChange(ReplayBlockChange.newBuilder().setX(Integer.MAX_VALUE))))),
                refusal("too many keyframes", "too many keyframes",
                        () -> frames(framed(ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.getDefaultInstance()).build(), ReplayLimits.MAX_KEYFRAMES + 1))),
                refusal("event batches out of order", "event batches out of order", () -> file(
                        ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().setStartMs(10).addEvents(ReplayEvent.newBuilder().setDeltaMs(5))).build(),
                        ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().setStartMs(14)).build())),
                refusal("too many events", "too many events", ViewerRefusalsTest::manyEvents),
                refusal("replay download is empty", TRUNCATED, () -> new byte[0]),
                refusal("v4 record length does not match its contents", VERSION_FOUR, ViewerRefusalsTest::versionFour),
                refusal("truncated v4 replay", VERSION_FOUR, ViewerRefusalsTest::versionFour),
                refusal("invalid snapshot size", VERSION_FOUR, ViewerRefusalsTest::versionFour));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("refusals")
    void theScanRefusesEveryFileTheViewerRefuses(String viewerRefusal, String scanRefusal, Supplier<byte[]> replay) throws IOException {
        assertEquals(scanRefusal, problem(replay.get()), viewerRefusal);
    }

    @Test
    void everyViewerRefusalHasAScanCounterpart() throws IOException {
        Set<String> covered = refusals().map(arguments -> String.valueOf(arguments.get()[0])).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(fixture(), covered);
    }

    private static Arguments refusal(String viewerRefusal, String scanRefusal, Supplier<byte[]> replay) {
        return Arguments.of(viewerRefusal, scanRefusal, replay);
    }

    private static Set<String> fixture() throws IOException {
        try (InputStream file = ViewerRefusalsTest.class.getResourceAsStream(FIXTURE)) {
            assertNotNull(file, FIXTURE);
            return new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private static ReplayFrame section(ReplayWorldSection.Builder section) {
        return ReplayFrame.newBuilder().setSection(section).build();
    }

    private static ReplayFrame events(ReplayEvent.Builder event) {
        return ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().addEvents(event)).build();
    }

    private static ReplayFrame keyframeOfType(int type) {
        return ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.newBuilder()
                .addEntities(ReplayEntitySnapshot.newBuilder().setType(type))).build();
    }

    private static byte[] delimited(ReplayFrame frame) {
        return fields(out -> {
            out.writeUInt32NoTag(frame.getSerializedSize());
            frame.writeTo(out);
        });
    }

    private static byte[] gzipped(byte[] frames) {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(frames);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return prefixed(compressed.toByteArray());
    }

    private static byte[] versionFour() {
        return withVersion(4, List.of(header(), end()));
    }

    private static byte[] incompressible() {
        Random random = new Random(7);
        byte[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".getBytes(StandardCharsets.US_ASCII);
        List<ReplayFrame> body = new ArrayList<>();
        long written = 0;
        while (written <= ReplayLimits.MAX_COMPRESSED_BYTES * 2) {
            byte[] text = new byte[ReplayLimits.MAX_FRAME_BYTES - 64];
            for (int index = 0; index < text.length; index++) text[index] = alphabet[random.nextInt(alphabet.length)];
            body.add(ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder().addValues(new String(text, StandardCharsets.US_ASCII))).build());
            written += text.length;
        }
        return file(body.toArray(new ReplayFrame[0]));
    }

    private static byte[] inflated() {
        ReplayFrame repeated = ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder()
                .addValues("a".repeat(ReplayLimits.MAX_FRAME_BYTES - 64))).build();
        int copies = (int) (ReplayLimits.MAX_UNCOMPRESSED_BYTES / repeated.getSerializedSize()) + 1;
        return frames(framed(repeated, copies));
    }

    private static byte[] heavyWorld() {
        ByteString light = ByteString.copyFrom(new byte[ReplayLimits.SECTION_LIGHT_BYTES]);
        ReplayWorldSection.Builder heavy = ReplayWorldSection.newBuilder()
                .addAllStates(Collections.nCopies(ReplayLimits.SECTION_STATES, 1))
                .setSkyLight(light)
                .setBlockLight(light)
                .addAllBiomes(Collections.nCopies(ReplayLimits.BIOME_CELLS, 0));
        long cost = (long) ReplayLimits.SECTION_STATES * Short.BYTES + 2L * ReplayLimits.SECTION_LIGHT_BYTES + (long) ReplayLimits.BIOME_CELLS * Integer.BYTES;
        int sections = (int) (ReplayLimits.MAX_WORLD_BYTES / cost) + 1;
        List<ReplayFrame> frames = framed(section(heavy), sections);
        frames.add(1, strings(1));
        frames.add(2, palette(2));
        return frames(frames);
    }

    private static byte[] manyEvents() {
        byte[] emptyEvent = {(byte) (ReplayEventBatch.EVENTS_FIELD_NUMBER << 3 | WireFormat.WIRETYPE_LENGTH_DELIMITED), 0};
        int perFrame = (ReplayLimits.MAX_FRAME_BYTES - 16) / emptyEvent.length;
        byte[] batch = new byte[perFrame * emptyEvent.length];
        for (int index = 0; index < perFrame; index++) System.arraycopy(emptyEvent, 0, batch, index * emptyEvent.length, emptyEvent.length);
        int frameCount = (int) (ReplayLimits.MAX_EVENTS / perFrame) + 1;
        return rawFile(Collections.nCopies(frameCount, rawFrame(ReplayFrame.EVENTS_FIELD_NUMBER, batch)));
    }
}
