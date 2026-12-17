package gg.modl.minecraft.replay.recording;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

interface ComposeTarget {
    OutputStream open() throws IOException;

    InputStream read() throws IOException;

    void discard() throws IOException;
}
