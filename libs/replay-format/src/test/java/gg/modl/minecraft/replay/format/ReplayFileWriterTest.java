package gg.modl.minecraft.replay.format;

import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReplayFileWriterTest {
    @Test
    void framesRoundTripBehindTheMagicAndVersion() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ReplayFrame header = ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder().setFormatVersion(5).setReplayId("r")).build();
        ReplayEnd end = ReplayEnd.newBuilder().setDurationMs(42).build();
        try (ReplayFileWriter writer = new ReplayFileWriter(out)) {
            writer.write(header);
            writer.end(end);
        }
        byte[] file = out.toByteArray();
        assertArrayEquals(new byte[]{'M', 'O', 'D', 'L', 0, 5}, Arrays.copyOf(file, 6));
        try (ReplayFileReader reader = ReplayFileReader.open(new ByteArrayInputStream(file), ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            assertEquals(header, reader.next());
            assertEquals(ReplayFrame.newBuilder().setEnd(end).build(), reader.next());
            assertNull(reader.next());
        }
        assertNull(ReplayTestFiles.problem(file));
    }

    @Test
    void theUncheckedWriterWritesFramesTheScanRefuses() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ReplayFileWriter writer = ReplayFileWriter.unchecked(out)) {
            writer.write(ReplayTestFiles.end());
        }
        assertEquals("missing header", ReplayTestFiles.problem(out.toByteArray()));
    }

    @Test
    void aCheckedWriterSeesEveryFrameItWritesAndTheFileStillReadsBack() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<byte[]> seen = new ArrayList<>();
        ReplayFrame header = ReplayTestFiles.header();
        ReplayFrame strings = ReplayTestFiles.strings(300);
        ReplayFrame end = ReplayTestFiles.end();
        try (ReplayFileWriter writer = new ReplayFileWriter(out, recording(seen))) {
            writer.write(header);
            writer.write(strings);
            writer.end(end.getEnd());
        }

        assertEquals(3, seen.size());
        assertArrayEquals(strings.toByteArray(), seen.get(1));
        try (ReplayFileReader reader = ReplayFileReader.open(new ByteArrayInputStream(out.toByteArray()), ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            assertEquals(header, reader.next());
            assertEquals(strings, reader.next());
            assertEquals(end, reader.next());
            assertNull(reader.next());
        }
        assertNull(ReplayTestFiles.problem(out.toByteArray()));
    }

    @Test
    void theDefaultWriterRefusesAFrameBeforeItIsWrittenAndAnyFrameAfterTheEnd() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ReplayFileWriter writer = new ReplayFileWriter(out)) {
            ReplayFormatException early = assertThrows(ReplayFormatException.class, () -> writer.end(ReplayEnd.getDefaultInstance()));
            assertEquals("missing header", early.getMessage());
        }
        try (ReplayFileWriter writer = new ReplayFileWriter(new ByteArrayOutputStream())) {
            writer.write(ReplayTestFiles.header());
            writer.end(ReplayEnd.getDefaultInstance());
            ReplayFormatException late = assertThrows(ReplayFormatException.class, () -> writer.write(ReplayTestFiles.strings(1)));
            assertEquals("data after the end frame", late.getMessage());
        }
    }

    @Test
    void theDefaultWriterWritesTheEndFrameOnlyThroughEnd() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ReplayFileWriter writer = new ReplayFileWriter(out)) {
            writer.write(ReplayTestFiles.header());
            ReplayFormatException refused = assertThrows(ReplayFormatException.class, () -> writer.write(ReplayTestFiles.end()));
            assertEquals("end frame outside the end of the file", refused.getMessage());
            writer.end(ReplayTestFiles.end().getEnd());
        }
        assertNull(ReplayTestFiles.problem(out.toByteArray()));
    }

    @Test
    void anotherFormatIsRefused() {
        byte[] gzip = {0x1f, (byte) 0x8b, 8, 0, 0, 0, 0, 0};
        assertThrows(ReplayFormatException.class, () -> ReplayFileReader.open(new ByteArrayInputStream(gzip), ReplayLimits.MAX_UNCOMPRESSED_BYTES));
    }

    private static ReplayFrameCheck recording(List<byte[]> seen) {
        return new ReplayFrameCheck() {
            @Override
            public void accept(byte[] frame) {
                seen.add(frame.clone());
            }

            @Override
            public void acceptEnd(byte[] frame) {
                seen.add(frame.clone());
            }

            @Override
            public void finish() {
            }
        };
    }
}
