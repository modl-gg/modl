package gg.modl.minecraft.replay.format;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class LegacyCopyStream extends InputStream implements LegacyRecordSink {
    private final InputStream source;
    private final OutputStream target;
    private boolean copying = true;

    LegacyCopyStream(InputStream source, OutputStream target) {
        this.source = source;
        this.target = target;
    }

    @Override
    public void boundary() {
        copying = false;
    }

    @Override
    public void record(int type) throws IOException {
        copying = LegacyReplayScan.isKnown(type) && !LegacyReplayScan.isChat(type);
        if (copying) copy(type);
    }

    @Override
    public int read() throws IOException {
        int value = source.read();
        if (copying && value >= 0) copy(value);
        return value;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        int read = source.read(buffer, offset, length);
        if (copying && read > 0) copy(buffer, offset, read);
        return read;
    }

    private void copy(int value) throws IOException {
        try {
            target.write(value);
        } catch (IOException e) {
            throw new CallerStreamException(e);
        }
    }

    private void copy(byte[] buffer, int offset, int length) throws IOException {
        try {
            target.write(buffer, offset, length);
        } catch (IOException e) {
            throw new CallerStreamException(e);
        }
    }
}
