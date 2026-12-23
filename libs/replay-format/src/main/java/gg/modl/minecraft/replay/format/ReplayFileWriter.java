package gg.modl.minecraft.replay.format;

import com.google.protobuf.CodedOutputStream;
import gg.modl.proto.modl.v1.ReplayEnd;
import gg.modl.proto.modl.v1.ReplayFrame;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.GZIPOutputStream;

public final class ReplayFileWriter implements Closeable {
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int MAX_LENGTH_BYTES = 5;

    private final OutputStream compressed;
    private final ReplayFrameCheck check;
    private final byte[] length = new byte[MAX_LENGTH_BYTES];

    public ReplayFileWriter(OutputStream target) throws IOException {
        this(target, ReplayFileScan.streaming());
    }

    ReplayFileWriter(OutputStream target, ReplayFrameCheck check) throws IOException {
        target.write(ReplayFileFormat.magic());
        target.write(ReplayFileFormat.versionBytes());
        this.compressed = new BufferedOutputStream(new GZIPOutputStream(target, BUFFER_BYTES), BUFFER_BYTES);
        this.check = check;
    }

    public static ReplayFileWriter unchecked(OutputStream target) throws IOException {
        return new ReplayFileWriter(target, ReplayFrameCheck.NONE);
    }

    public void write(ReplayFrame frame) throws IOException {
        byte[] bytes = serialized(frame);
        check.accept(bytes);
        append(bytes);
    }

    public void end(ReplayEnd end) throws IOException {
        byte[] bytes = serialized(ReplayFrame.newBuilder().setEnd(end).build());
        check.acceptEnd(bytes);
        append(bytes);
        check.finish();
    }

    private static byte[] serialized(ReplayFrame frame) throws IOException {
        int size = frame.getSerializedSize();
        if (size > ReplayLimits.MAX_FRAME_BYTES) {
            throw new IOException("Replay frame of " + size + " bytes exceeds the frame limit");
        }
        return frame.toByteArray();
    }

    private void append(byte[] bytes) throws IOException {
        CodedOutputStream prefix = CodedOutputStream.newInstance(length);
        prefix.writeUInt32NoTag(bytes.length);
        compressed.write(length, 0, prefix.getTotalBytesWritten());
        compressed.write(bytes);
    }

    @Override
    public void close() throws IOException {
        compressed.close();
    }
}
