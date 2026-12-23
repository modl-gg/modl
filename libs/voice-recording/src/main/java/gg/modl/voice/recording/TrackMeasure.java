package gg.modl.voice.recording;

import java.io.OutputStream;
import java.util.zip.CRC32;

final class TrackMeasure extends OutputStream {
    private final CRC32 crc = new CRC32();
    private long size;

    @Override
    public void write(int b) {
        crc.update(b);
        size++;
    }

    @Override
    public void write(byte[] data, int offset, int length) {
        crc.update(data, offset, length);
        size += length;
    }

    long size() {
        return size;
    }

    long crc() {
        return crc.getValue();
    }
}
