package gg.modl.minecraft.replay.format;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

final class EndAwareInputStream extends FilterInputStream {
    private boolean ended;

    EndAwareInputStream(InputStream source) {
        super(source);
    }

    boolean ended() {
        return ended;
    }

    @Override
    public int read() throws IOException {
        int value = in.read();
        if (value < 0) ended = true;
        return value;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        int read = in.read(buffer, offset, length);
        if (read < 0) ended = true;
        return read;
    }
}
