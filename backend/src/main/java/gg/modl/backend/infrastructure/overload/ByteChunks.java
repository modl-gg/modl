package gg.modl.backend.infrastructure.overload;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

final class ByteChunks {
    static final int SMALLEST_CHUNK = 4 * 1024;
    static final int LARGEST_CHUNK = 64 * 1024;

    private final List<byte[]> chunks = new ArrayList<>();
    private int lastLength;
    private long size;

    long size() {
        return size;
    }

    int missingRoom() {
        boolean full = chunks.isEmpty() || lastLength == chunks.getLast().length;
        return full ? nextChunkSize() : 0;
    }

    void addRoom(int bytes) {
        chunks.add(new byte[bytes]);
        lastLength = 0;
    }

    int fillFrom(InputStream source, int atMost) throws IOException {
        byte[] last = chunks.getLast();
        int read = source.read(last, lastLength, Math.min(atMost, last.length - lastLength));
        if (read > 0) {
            filled(read);
        }
        return read;
    }

    int copyFrom(byte[] source, int offset, int length) {
        byte[] last = chunks.getLast();
        int copied = Math.min(length, last.length - lastLength);
        System.arraycopy(source, offset, last, lastLength, copied);
        filled(copied);
        return copied;
    }

    void writeTo(OutputStream target) throws IOException {
        for (int index = 0; index < count(); index++) {
            target.write(chunk(index), 0, lengthOf(index));
        }
    }

    void clear() {
        chunks.clear();
        lastLength = 0;
        size = 0;
    }

    int count() {
        return chunks.size();
    }

    byte[] chunk(int index) {
        return chunks.get(index);
    }

    int lengthOf(int index) {
        return index == chunks.size() - 1 ? lastLength : chunks.get(index).length;
    }

    private int nextChunkSize() {
        return chunks.isEmpty() ? SMALLEST_CHUNK : Math.min(LARGEST_CHUNK, chunks.getLast().length * 2);
    }

    private void filled(int bytes) {
        lastLength += bytes;
        size += bytes;
    }
}
