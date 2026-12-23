package gg.modl.minecraft.replay.format;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.WireFormat;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayBlockState;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayStringTable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class ReplayTestFiles {
    private static final int BUFFER_BYTES = 8192;
    private static final int MAX_FRAME_LENGTH_BYTES = 5;
    private static final Set<String> READER_CLASSIFICATIONS = Set.of("Replay file is malformed", "Replay file is truncated");

    private ReplayTestFiles() {
    }

    static ReplayFrame header() {
        return ReplayFrame.newBuilder().setHeader(ReplayHeader.newBuilder()
                .setFormatVersion(ReplayFileFormat.FORMAT_VERSION).setReplayId("r")).build();
    }

    static ReplayFrame end() {
        return ReplayFrame.newBuilder().setEnd(ReplayEnd.getDefaultInstance()).build();
    }

    static byte[] file(ReplayFrame... body) {
        List<ReplayFrame> frames = new ArrayList<>();
        frames.add(header());
        frames.addAll(Arrays.asList(body));
        frames.add(end());
        return frames(frames);
    }

    static byte[] frames(List<ReplayFrame> frames) {
        return withVersion(ReplayFileFormat.FORMAT_VERSION, frames);
    }

    static byte[] withVersion(int version, List<ReplayFrame> frames) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (ReplayFileWriter writer = new ReplayFileWriter(out)) {
                for (ReplayFrame frame : frames) writer.write(frame);
            }
            byte[] file = out.toByteArray();
            file[4] = (byte) (version >>> 8);
            file[5] = (byte) version;
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<ReplayFrame> framed(ReplayFrame frame, int copies) {
        List<ReplayFrame> frames = new ArrayList<>();
        frames.add(header());
        frames.addAll(Collections.nCopies(copies, frame));
        frames.add(end());
        return frames;
    }

    static byte[] rawFile(List<byte[]> body) {
        ByteArrayOutputStream gzipped = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(gzipped)) {
            CodedOutputStream out = CodedOutputStream.newInstance(gzip);
            List<byte[]> frames = new ArrayList<>();
            frames.add(header().toByteArray());
            frames.addAll(body);
            frames.add(end().toByteArray());
            for (byte[] frame : frames) {
                out.writeUInt32NoTag(frame.length);
                out.writeRawBytes(frame);
            }
            out.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return prefixed(gzipped.toByteArray());
    }

    static byte[] prefixed(byte[] compressed) {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.writeBytes(ReplayFileFormat.magic());
        file.writeBytes(ReplayFileFormat.versionBytes());
        file.writeBytes(compressed);
        return file.toByteArray();
    }

    static byte[] rawFrame(int kind, byte[] body) {
        return fields(out -> out.writeByteArray(kind, body));
    }

    static byte[] fields(Fields fields) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            CodedOutputStream out = CodedOutputStream.newInstance(bytes);
            fields.write(out);
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        for (byte[] part : parts) joined.writeBytes(part);
        return joined.toByteArray();
    }

    static byte[] tag(int field, int wireType) {
        return fields(out -> out.writeTag(field, wireType));
    }

    static byte[] startGroup(int field) {
        return tag(field, WireFormat.WIRETYPE_START_GROUP);
    }

    static ReplayFrame palette(int states) {
        return ReplayFrame.newBuilder().setBlockPalette(ReplayBlockPalette.newBuilder()
                .addAllStates(Collections.nCopies(states, air()))).build();
    }

    static ReplayBlockState air() {
        return ReplayBlockState.newBuilder().setName(ReplayFileFormat.AIR_BLOCK_STATE).build();
    }

    static ReplayFrame strings(int values) {
        return ReplayFrame.newBuilder().setStrings(ReplayStringTable.newBuilder()
                .addAllValues(Collections.nCopies(values, "b"))).build();
    }

    static String problem(byte[] file) throws IOException {
        String scanned = scanned(file);
        List<byte[]> frames = decodedFrames(file);
        if (frames != null) requireSameVerdict(scanned, streamed(frames));
        return scanned;
    }

    static String streamed(List<byte[]> frames) {
        ReplayFrameCheck check = ReplayFileScan.streaming();
        try {
            for (byte[] frame : frames) check.accept(frame);
            check.finish();
            return null;
        } catch (ReplayFormatException e) {
            return e.getMessage();
        }
    }

    static String scanned(byte[] file) throws IOException {
        try (ReplayFileReader reader = ReplayFileReader.open(new ByteArrayInputStream(file), ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            ReplayFileScan.scan(reader);
            return null;
        } catch (ReplayFormatException e) {
            return e.getMessage();
        }
    }

    private static void requireSameVerdict(String scanned, String streamed) {
        if (scanned != null && READER_CLASSIFICATIONS.contains(scanned)) {
            assertNotNull(streamed, "the streaming check accepts a frame the file scan refuses as " + scanned);
        } else {
            assertEquals(scanned, streamed, "the streaming check and the file scan disagree");
        }
    }

    private static List<byte[]> decodedFrames(byte[] file) {
        int prefix = ReplayFileFormat.prefixLength();
        if (file.length < prefix || file.length > ReplayLimits.MAX_COMPRESSED_BYTES || !ReplayFileFormat.hasMagic(file)
                || ReplayFileFormat.versionOf(file) != ReplayFileFormat.FORMAT_VERSION) {
            return null;
        }
        try (InputStream decoded = SingleMemberGzipInputStream.open(new ByteArrayInputStream(file, prefix, file.length - prefix), BUFFER_BYTES)) {
            CodedInputStream in = CodedInputStream.newInstance(decoded);
            List<byte[]> frames = new ArrayList<>();
            while (!in.isAtEnd()) {
                int start = in.getTotalBytesRead();
                long length = in.readRawVarint64();
                boolean framed = in.getTotalBytesRead() - start <= MAX_FRAME_LENGTH_BYTES && length >= 0 && length <= ReplayLimits.MAX_FRAME_BYTES;
                if (!framed || in.getTotalBytesRead() + length > ReplayLimits.MAX_UNCOMPRESSED_BYTES) return null;
                frames.add(in.readRawBytes((int) length));
            }
            return frames;
        } catch (IOException e) {
            return null;
        }
    }

    interface Fields {
        void write(CodedOutputStream out) throws IOException;
    }
}
