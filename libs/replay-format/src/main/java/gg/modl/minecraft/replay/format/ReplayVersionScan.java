package gg.modl.minecraft.replay.format;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;

public final class ReplayVersionScan {
    private static final int BUFFER_BYTES = 64 * 1024;

    private ReplayVersionScan() {
    }

    public static int scan(InputStream source) throws IOException {
        PushbackInputStream peekable = new PushbackInputStream(source, ReplayFileFormat.prefixLength());
        ReplayLayout layout = ReplayLayout.of(head(peekable));
        if (layout == ReplayLayout.FRAMED) return framed(peekable);
        return legacy(peekable, layout == ReplayLayout.GZIPPED_LEGACY);
    }

    private static byte[] head(PushbackInputStream source) throws IOException {
        byte[] head = new byte[ReplayFileFormat.prefixLength()];
        int filled = 0;
        while (filled < head.length) {
            int read = source.read(head, filled, head.length - filled);
            if (read < 0) break;
            filled += read;
        }
        source.unread(head, 0, filled);
        return filled == head.length ? head : new byte[0];
    }

    private static int framed(InputStream source) throws IOException {
        try (ReplayFileReader reader = ReplayFileReader.open(source, ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            ReplayFileScan.scan(reader);
            return ReplayFileFormat.FORMAT_VERSION;
        }
    }

    private static int legacy(InputStream source, boolean gzipped) throws IOException {
        InputStream raw = new BoundedInputStream(new SourceInputStream(source), ReplayLimits.MAX_COMPRESSED_BYTES, "compressed");
        try (InputStream decoded = new BufferedInputStream(gzipped ? gunzipped(raw) : raw, BUFFER_BYTES)) {
            int version = LegacyReplayScan.scan(decoded);
            drain(decoded);
            return version;
        } catch (IOException e) {
            throw ReplayFileReader.classified(e, false);
        }
    }

    private static InputStream gunzipped(InputStream raw) throws IOException {
        return new BoundedInputStream(SingleMemberGzipInputStream.open(raw, BUFFER_BYTES), ReplayLimits.MAX_UNCOMPRESSED_BYTES, "uncompressed");
    }

    private static void drain(InputStream source) throws IOException {
        byte[] buffer = new byte[BUFFER_BYTES];
        int read;
        do {
            read = source.read(buffer);
        } while (read >= 0);
    }
}
