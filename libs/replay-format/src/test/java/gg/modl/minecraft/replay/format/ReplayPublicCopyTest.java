package gg.modl.minecraft.replay.format;

import gg.modl.proto.modl.v1.ReplayChat;
import gg.modl.proto.modl.v1.ReplayChatKind;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayKeyframe;
import gg.modl.proto.modl.v1.ReplayWorldTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;

import static gg.modl.minecraft.replay.format.LegacyReplayFiles.payload;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReplayPublicCopyTest {
    private static final String SECRET = "meet me at the hidden base";
    private static final String SENDER = "7f3c0a52-9d6e-4a3b-8a55-0d1f2e3c4b5a";
    private static final int UNKNOWN_EVENT = 60;
    private static final int UNKNOWN_FRAME = 40;
    private static final int UNKNOWN_FIELD = 50;

    @Test
    void chatOfEveryKindLeavesAndEveryOtherEventKeepsItsTime() throws IOException {
        byte[] file = ReplayTestFiles.frames(Arrays.asList(
                ReplayTestFiles.header(),
                keyframe(),
                batch(100, chat(5, ReplayChatKind.REPLAY_CHAT_KIND_PLAYER), time(10, 1), chat(20, ReplayChatKind.REPLAY_CHAT_KIND_SYSTEM),
                        chat(30, ReplayChatKind.REPLAY_CHAT_KIND_ACTION_BAR), time(40, 2), time(0, 3), chat(50, ReplayChatKind.REPLAY_CHAT_KIND_PLAYER)),
                batch(300, time(7, 4)),
                end(1_000, 8, 1)));

        byte[] copy = copyOf(file);

        assertEquals(Arrays.asList(
                ReplayTestFiles.header(),
                keyframe(),
                batch(100, time(15, 1), time(90, 2), time(0, 3)),
                batch(300, time(7, 4)),
                end(1_000, 4, 1)), framesOf(copy));
        assertNoTrace(contentOf(copy));
        assertNull(ReplayTestFiles.problem(copy));
    }

    @Test
    void aBatchThatHeldOnlyChatIsLeftOut() throws IOException {
        byte[] file = ReplayTestFiles.frames(Arrays.asList(
                ReplayTestFiles.header(), batch(100, chat(5, ReplayChatKind.REPLAY_CHAT_KIND_PLAYER)), end(200, 1, 0)));

        assertEquals(Arrays.asList(ReplayTestFiles.header(), end(200, 0, 0)), framesOf(copyOf(file)));
    }

    @Test
    void aReplayWithoutChatKeepsItsFrames() throws IOException {
        List<ReplayFrame> frames = Arrays.asList(
                ReplayTestFiles.header(), ReplayTestFiles.strings(3), keyframe(), batch(0, time(1, 1), time(2, 2)), end(50, 2, 1));

        assertEquals(frames, framesOf(copyOf(ReplayTestFiles.frames(frames))));
    }

    @Test
    void whatThisBuildDoesNotKnowIsLeftOut() throws IOException {
        byte[] unknownEvent = ReplayTestFiles.fields(out -> {
            out.writeUInt32(ReplayEvent.DELTA_MS_FIELD_NUMBER, 3);
            out.writeString(UNKNOWN_EVENT, SECRET);
        });
        byte[] keyframe = ReplayTestFiles.fields(out -> {
            out.writeUInt32(ReplayKeyframe.TIME_MS_FIELD_NUMBER, 0);
            out.writeString(UNKNOWN_FIELD, SECRET);
        });
        byte[] events = ReplayTestFiles.fields(out -> {
            out.writeByteArray(ReplayEventBatch.EVENTS_FIELD_NUMBER, unknownEvent);
            out.writeByteArray(ReplayEventBatch.EVENTS_FIELD_NUMBER, time(4, 1).toByteArray());
        });
        byte[] file = ReplayTestFiles.rawFile(Arrays.asList(
                ReplayTestFiles.rawFrame(ReplayFrame.KEYFRAME_FIELD_NUMBER, keyframe),
                ReplayTestFiles.rawFrame(UNKNOWN_FRAME, SECRET.getBytes(StandardCharsets.UTF_8)),
                ReplayTestFiles.rawFrame(ReplayFrame.EVENTS_FIELD_NUMBER, events)));

        byte[] copy = copyOf(file);

        assertEquals(Arrays.asList(ReplayTestFiles.header(), keyframe(), batch(0, time(7, 1)), end(0, 1, 0)), framesOf(copy));
        assertNoTrace(contentOf(copy));
    }

    @Test
    void aRefusedSourceIsRefused() {
        byte[] withoutEnd = ReplayTestFiles.frames(Arrays.asList(ReplayTestFiles.header(), keyframe()));
        byte[] withoutHeader = ReplayTestFiles.frames(Arrays.asList(keyframe(), ReplayTestFiles.end()));

        assertEquals("missing end frame", assertThrows(ReplayFormatException.class, () -> copyOf(withoutEnd)).getMessage());
        assertEquals("missing header", assertThrows(ReplayFormatException.class, () -> copyOf(withoutHeader)).getMessage());
        assertThrows(ReplayFormatException.class, () -> copyOf(new byte[]{1, 2, 3}));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 4})
    void aLegacyReplayLosesItsChatAndNothingElse(int version) throws IOException {
        LegacyReplayFiles file = legacy(version).chat(SECRET).record(LegacyReplayFiles.REMOVE_ENTITY, payload().i32(7))
                .chat(SECRET).chat("").record(LegacyReplayFiles.REMOVE_ENTITY, payload().i32(8)).chat(SECRET);
        byte[] expected = legacy(version).record(LegacyReplayFiles.REMOVE_ENTITY, payload().i32(7))
                .record(LegacyReplayFiles.REMOVE_ENTITY, payload().i32(8)).bytes();

        byte[] plain = copyOf(file.bytes());
        byte[] gzipped = copyOf(file.gzipped());

        assertArrayEquals(expected, plain);
        assertArrayEquals(expected, gunzip(gzipped));
        assertEquals(version, ReplayVersionScan.scan(new ByteArrayInputStream(plain)));
        assertEquals(version, ReplayVersionScan.scan(new ByteArrayInputStream(gzipped)));
    }

    @Test
    void anUnknownLegacyRecordIsLeftOutAndEndsAReplayWithoutRecordLengths() throws IOException {
        LegacyReplayFiles unknown = payload().text(SECRET);
        LegacyReplayFiles removal = payload().i32(7);

        assertArrayEquals(legacy(4).record(LegacyReplayFiles.REMOVE_ENTITY, removal).bytes(),
                copyOf(legacy(4).record(0x12, unknown).record(LegacyReplayFiles.REMOVE_ENTITY, removal).bytes()));
        assertArrayEquals(legacy(3).record(LegacyReplayFiles.REMOVE_ENTITY, removal).bytes(),
                copyOf(legacy(3).record(LegacyReplayFiles.REMOVE_ENTITY, removal).record(0x12, unknown).chat(SECRET).bytes()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/fixtures/v5/latest.modlreplay", "/fixtures/v5/1.21.modlreplay", "/fixtures/v5/legacy.modlreplay",
            "/fixtures/v4/golden.modlreplay", "/fixtures/v4/minimal.modlreplay"})
    void aRecordedReplayKeepsItsVersion(String fixture) throws IOException {
        byte[] file;
        try (InputStream source = ReplayPublicCopyTest.class.getResourceAsStream(fixture)) {
            file = source.readAllBytes();
        }

        assertEquals(ReplayVersionScan.scan(new ByteArrayInputStream(file)), ReplayVersionScan.scan(new ByteArrayInputStream(copyOf(file))));
    }

    @Test
    void theStreamsOfTheCallerStayOpen() throws IOException {
        for (byte[] file : new byte[][]{ReplayTestFiles.file(), legacy(4).bytes(), legacy(4).gzipped()}) {
            CloseCounter closed = new CloseCounter();
            ReplayPublicCopy.write(closed.watching(new ByteArrayInputStream(file)), closed.watching(new ByteArrayOutputStream()));
            assertEquals(0, closed.count);
        }
    }

    @Test
    void aTargetThatFailsIsNotAFormatProblem() {
        for (byte[] file : new byte[][]{ReplayTestFiles.file(), legacy(4).bytes(), legacy(4).gzipped()}) {
            IOException failure = assertThrows(IOException.class, () -> ReplayPublicCopy.write(new ByteArrayInputStream(file), new FullDisk()));
            assertEquals("No space left on device", failure.getMessage());
        }
    }

    private static LegacyReplayFiles legacy(int version) {
        return LegacyReplayFiles.withBlocks(version, new int[][]{{0, 64, 0, 1}});
    }

    private static ReplayFrame keyframe() {
        return ReplayFrame.newBuilder().setKeyframe(ReplayKeyframe.getDefaultInstance()).build();
    }

    private static ReplayFrame batch(int startMs, ReplayEvent... events) {
        return ReplayFrame.newBuilder().setEvents(ReplayEventBatch.newBuilder().setStartMs(startMs).addAllEvents(Arrays.asList(events))).build();
    }

    private static ReplayEvent time(int deltaMs, long timeOfDay) {
        return ReplayEvent.newBuilder().setDeltaMs(deltaMs).setWorldTime(ReplayWorldTime.newBuilder().setTimeOfDay(timeOfDay)).build();
    }

    private static ReplayEvent chat(int deltaMs, ReplayChatKind kind) {
        return ReplayEvent.newBuilder().setDeltaMs(deltaMs)
                .setChat(ReplayChat.newBuilder().setKind(kind).setComponentJson("{\"text\":\"" + SECRET + "\"}").setSenderUuid(SENDER)).build();
    }

    private static ReplayFrame end(int durationMs, int events, int keyframes) {
        return ReplayFrame.newBuilder().setEnd(ReplayEnd.newBuilder()
                .setDurationMs(durationMs).setEventCount(events).setKeyframeCount(keyframes)).build();
    }

    private static byte[] copyOf(byte[] file) throws IOException {
        ByteArrayOutputStream copy = new ByteArrayOutputStream();
        ReplayPublicCopy.write(new ByteArrayInputStream(file), copy);
        return copy.toByteArray();
    }

    private static List<ReplayFrame> framesOf(byte[] file) throws IOException {
        try (ReplayFileReader reader = ReplayFileReader.open(new ByteArrayInputStream(file), ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            List<ReplayFrame> frames = new ArrayList<>();
            for (ReplayFrame frame = reader.next(); frame != null; frame = reader.next()) frames.add(frame);
            return frames;
        }
    }

    private static byte[] contentOf(byte[] framed) throws IOException {
        return gunzip(Arrays.copyOfRange(framed, ReplayFileFormat.prefixLength(), framed.length));
    }

    private static byte[] gunzip(byte[] gzipped) throws IOException {
        try (InputStream content = new GZIPInputStream(new ByteArrayInputStream(gzipped))) {
            return content.readAllBytes();
        }
    }

    private static void assertNoTrace(byte[] content) {
        String text = new String(content, StandardCharsets.ISO_8859_1);
        assertFalse(text.contains(SECRET));
        assertFalse(text.contains(SENDER));
    }

    private static final class CloseCounter {
        private int count;

        private InputStream watching(InputStream source) {
            return new FilterInputStream(source) {
                @Override
                public void close() {
                    count++;
                }
            };
        }

        private OutputStream watching(OutputStream target) {
            return new FilterOutputStream(target) {
                @Override
                public void close() {
                    count++;
                }
            };
        }
    }

    private static final class FullDisk extends OutputStream {
        @Override
        public void write(int value) throws IOException {
            throw new IOException("No space left on device");
        }
    }
}
