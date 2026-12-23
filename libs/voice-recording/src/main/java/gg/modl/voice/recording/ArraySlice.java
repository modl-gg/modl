package gg.modl.voice.recording;

import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.CRC32;

final class ArraySlice extends OutputStream {
    private final byte[] target;
    private final int start;
    private final int end;
    private int position;

    ArraySlice(byte[] target, int start, int length) {
        this.target = target;
        this.start = start;
        this.end = start + length;
        this.position = start;
    }

    @Override
    public void write(int b) throws IOException {
        room(1);
        target[position++] = (byte) b;
    }

    @Override
    public void write(byte[] data, int offset, int length) throws IOException {
        room(length);
        System.arraycopy(data, offset, target, position, length);
        position += length;
    }

    boolean matches(long expectedCrc) {
        if (position != end) return false;
        CRC32 crc = new CRC32();
        crc.update(target, start, end - start);
        return crc.getValue() == expectedCrc;
    }

    private void room(int length) throws IOException {
        if (length > end - position) throw new IOException("The track grew past the size it was measured at");
    }
}
