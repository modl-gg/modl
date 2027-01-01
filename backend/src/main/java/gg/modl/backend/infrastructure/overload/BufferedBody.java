package gg.modl.backend.infrastructure.overload;

import com.google.protobuf.Descriptors.Descriptor;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import java.io.IOException;

public final class BufferedBody extends ServletInputStream {
    private static final int PROTO_VALUE_BYTES = 96;
    private static final int JSON_VALUE_BYTES = 256;
    private static final int TEXT_COPIES = 2;
    private static final int UNSIGNED_BYTE = 0xff;

    private final ByteChunks bytes;
    private final BodyLimit limit;
    private final MemoryLease memory;
    private int chunk;
    private int position;
    private int markedChunk;
    private int markedPosition;

    BufferedBody(ByteChunks bytes, BodyLimit limit, MemoryLease memory) {
        this.bytes = bytes;
        this.limit = limit;
        this.memory = memory;
    }

    public void admitProto(Descriptor message) throws IOException {
        reserveParsed(ProtoValues.count(fromTheStart(), message, limit.maxValues()), PROTO_VALUE_BYTES);
    }

    void admitJson() throws IOException {
        reserveParsed(JsonValues.count(fromTheStart(), limit.maxValues()), JSON_VALUE_BYTES);
    }

    BufferedBody fromTheStart() {
        return new BufferedBody(bytes, limit, memory);
    }

    private void reserveParsed(long values, int bytesPerValue) throws IOException {
        if (!memory.reserve(bytes.size() * TEXT_COPIES + values * bytesPerValue)) {
            throw RequestBodyRefusedException.overloaded();
        }
    }

    @Override
    public int read() {
        byte[] single = new byte[1];
        return read(single, 0, 1) < 0 ? -1 : single[0] & UNSIGNED_BYTE;
    }

    @Override
    public int read(byte[] target, int offset, int length) {
        if (length == 0) {
            return 0;
        }
        if (isFinished()) {
            return -1;
        }
        int copied = Math.min(length, bytes.lengthOf(chunk) - position);
        System.arraycopy(bytes.chunk(chunk), position, target, offset, copied);
        position += copied;
        return copied;
    }

    @Override
    public boolean isFinished() {
        while (chunk < bytes.count() && position == bytes.lengthOf(chunk)) {
            chunk++;
            position = 0;
        }
        return chunk == bytes.count();
    }

    @Override
    public boolean isReady() {
        return true;
    }

    @Override
    public void setReadListener(ReadListener listener) {
        throw new IllegalStateException("A buffered body is read at once");
    }

    @Override
    public boolean markSupported() {
        return true;
    }

    @Override
    public synchronized void mark(int readLimit) {
        markedChunk = chunk;
        markedPosition = position;
    }

    @Override
    public synchronized void reset() {
        chunk = markedChunk;
        position = markedPosition;
    }
}
