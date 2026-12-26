package gg.modl.minecraft.replay.format;

import java.io.IOException;
import java.io.PushbackInputStream;

enum ReplayLayout {
    FRAMED,
    LEGACY,
    GZIPPED_LEGACY;

    static ReplayLayout peek(PushbackInputStream source) throws IOException {
        byte[] head = new byte[ReplayFileFormat.prefixLength()];
        int filled = 0;
        while (filled < head.length) {
            int read = source.read(head, filled, head.length - filled);
            if (read < 0) break;
            filled += read;
        }
        source.unread(head, 0, filled);
        return of(filled == head.length ? head : new byte[0]);
    }

    private static ReplayLayout of(byte[] head) throws ReplayFormatException {
        if (head.length < ReplayFileFormat.prefixLength()) throw new ReplayFormatException("Replay file is too short");
        if (SingleMemberGzipInputStream.hasMagic(head)) return GZIPPED_LEGACY;
        if (!ReplayFileFormat.hasMagic(head)) throw new ReplayFormatException("Not a modl replay file");
        int version = ReplayFileFormat.versionOf(head);
        if (version < ReplayFileFormat.FORMAT_VERSION) return LEGACY;
        if (version == ReplayFileFormat.FORMAT_VERSION) return FRAMED;
        throw LegacyReplayScan.unsupported(version);
    }
}
