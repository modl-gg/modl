package gg.modl.minecraft.replay.format;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;

public final class ReplayVersionScan {
    private ReplayVersionScan() {
    }

    public static int scan(InputStream source) throws IOException {
        PushbackInputStream peekable = new PushbackInputStream(source, ReplayFileFormat.prefixLength());
        ReplayLayout layout = ReplayLayout.peek(peekable);
        if (layout == ReplayLayout.FRAMED) return framed(peekable);
        return LegacyReplayFile.read(peekable, layout == ReplayLayout.GZIPPED_LEGACY,
                decoded -> LegacyReplayScan.scan(decoded, LegacyRecordSink.NONE));
    }

    private static int framed(InputStream source) throws IOException {
        try (ReplayFileReader reader = ReplayFileReader.open(source, ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            ReplayFileScan.scan(reader);
            return ReplayFileFormat.FORMAT_VERSION;
        }
    }
}
