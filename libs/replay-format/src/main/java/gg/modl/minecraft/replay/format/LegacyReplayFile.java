package gg.modl.minecraft.replay.format;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;

final class LegacyReplayFile {
    private static final int BUFFER_BYTES = 64 * 1024;

    private LegacyReplayFile() {
    }

    static int read(InputStream source, boolean gzipped, Walk walk) throws IOException {
        InputStream raw = new BoundedInputStream(new SourceInputStream(source), ReplayLimits.MAX_COMPRESSED_BYTES, "compressed");
        try (InputStream decoded = new BufferedInputStream(gzipped ? gunzipped(raw) : raw, BUFFER_BYTES)) {
            int version = walk.versionOf(decoded);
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

    interface Walk {
        int versionOf(InputStream decoded) throws IOException;
    }
}
