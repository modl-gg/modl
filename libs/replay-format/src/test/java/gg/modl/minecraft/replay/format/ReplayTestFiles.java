package gg.modl.minecraft.replay.format;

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
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPOutputStream;

final class ReplayTestFiles {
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
        try (ReplayFileReader reader = ReplayFileReader.open(new ByteArrayInputStream(file), ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            ReplayFileScan.scan(reader);
            return null;
        } catch (ReplayFormatException e) {
            return e.getMessage();
        }
    }

    interface Fields {
        void write(CodedOutputStream out) throws IOException;
    }
}
