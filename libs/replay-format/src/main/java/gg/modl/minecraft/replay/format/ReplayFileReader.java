package gg.modl.minecraft.replay.format;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.InvalidProtocolBufferException;
import gg.modl.proto.modl.v1.ReplayFrame;
import org.jspecify.annotations.Nullable;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

public final class ReplayFileReader implements Closeable {
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int NO_FRAME = -1;
    private static final int MAX_FRAME_LENGTH_BYTES = 5;

    private final EndAwareInputStream decoded;
    private final CodedInputStream frames;

    private ReplayFileReader(EndAwareInputStream decoded) {
        this.decoded = decoded;
        this.frames = CodedInputStream.newInstance(decoded, BUFFER_BYTES);
    }

    public static ReplayFileReader open(InputStream source, long maxUncompressedBytes) throws IOException {
        InputStream raw = new BoundedInputStream(new SourceInputStream(source), ReplayLimits.MAX_COMPRESSED_BYTES, "compressed");
        try {
            byte[] prefix = new byte[ReplayFileFormat.prefixLength()];
            new DataInputStream(raw).readFully(prefix);
            if (!ReplayFileFormat.hasMagic(prefix)) throw new ReplayFormatException("Not a modl replay file");
            int version = ReplayFileFormat.versionOf(prefix);
            if (version != ReplayFileFormat.FORMAT_VERSION) {
                throw new ReplayFormatException("Unsupported replay format version " + version);
            }
            return new ReplayFileReader(new EndAwareInputStream(new BoundedInputStream(SingleMemberGzipInputStream.open(raw, BUFFER_BYTES), maxUncompressedBytes, "uncompressed")));
        } catch (IOException e) {
            throw classified(e, false);
        }
    }

    public @Nullable ReplayFrame next() throws IOException {
        byte @Nullable [] frame = nextRaw();
        if (frame == null) return null;
        try {
            return ReplayFrame.parseFrom(frame);
        } catch (IOException e) {
            throw classified(e);
        }
    }

    byte @Nullable [] nextRaw() throws IOException {
        try {
            int length = nextFrameLength();
            if (length == NO_FRAME) return null;
            return frames.readRawBytes(length);
        } catch (IOException e) {
            throw classified(e);
        }
    }

    public boolean scanNext(ReplayFrameVisitor visitor) throws IOException {
        try {
            int length = nextFrameLength();
            if (length == NO_FRAME) return false;
            int outer = frames.pushLimit(length);
            visitor.visit(frames);
            frames.skipRawBytes(frames.getBytesUntilLimit());
            frames.popLimit(outer);
            return true;
        } catch (IOException e) {
            throw classified(e);
        }
    }

    @Override
    public void close() throws IOException {
        try {
            decoded.close();
        } catch (IOException e) {
            throw classified(e);
        }
    }

    private int nextFrameLength() throws IOException {
        frames.resetSizeCounter();
        if (frames.isAtEnd()) return NO_FRAME;
        int start = frames.getTotalBytesRead();
        long length = frames.readRawVarint64();
        if (frames.getTotalBytesRead() - start > MAX_FRAME_LENGTH_BYTES || length < 0 || length > ReplayLimits.MAX_FRAME_BYTES) {
            throw new ReplayFormatException("Replay frame length " + Long.toUnsignedString(length) + " is out of range");
        }
        return (int) length;
    }

    private IOException classified(IOException failure) {
        return classified(failure, decoded.ended());
    }

    static IOException classified(IOException failure, boolean decodedEnded) {
        if (failure instanceof SourceReadException) return ((SourceReadException) failure).failure();
        if (failure instanceof ReplayFormatException) return failure;
        boolean cutShort = failure instanceof EOFException || (decodedEnded && failure instanceof InvalidProtocolBufferException);
        if (cutShort) return new ReplayFormatException("Replay file is truncated", failure);
        return new ReplayFormatException("Replay file is malformed", failure);
    }
}
