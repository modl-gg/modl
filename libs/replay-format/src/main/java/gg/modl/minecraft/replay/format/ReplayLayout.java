package gg.modl.minecraft.replay.format;

enum ReplayLayout {
    FRAMED,
    LEGACY,
    GZIPPED_LEGACY;

    static ReplayLayout of(byte[] head) throws ReplayFormatException {
        if (head.length < ReplayFileFormat.prefixLength()) throw new ReplayFormatException("Replay file is too short");
        if (SingleMemberGzipInputStream.hasMagic(head)) return GZIPPED_LEGACY;
        if (!ReplayFileFormat.hasMagic(head)) throw new ReplayFormatException("Not a modl replay file");
        int version = ReplayFileFormat.versionOf(head);
        if (version < ReplayFileFormat.FORMAT_VERSION) return LEGACY;
        if (version == ReplayFileFormat.FORMAT_VERSION) return FRAMED;
        throw LegacyReplayScan.unsupported(version);
    }
}
