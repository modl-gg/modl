package gg.modl.voice.format;

public enum VoiceRefusal {
    ARCHIVE_TOO_LARGE("archive too large"),
    ARCHIVE_TRUNCATED("archive is truncated"),
    CENTRAL_DIRECTORY_MISMATCH("central directory does not match local headers"),
    COMPRESSED_ENTRY("compressed entry"),
    DATA_DESCRIPTOR_PRESENT("data descriptor present"),
    DUPLICATE_ENTRY("duplicate entry"),
    DURATION_MISMATCH("duration does not match manifest"),
    DURATION_TOO_LONG("duration too long"),
    ENTRY_CHECKSUM_MISMATCH("entry checksum mismatch"),
    ENTRY_NAME_OUTSIDE_SCHEME("entry name outside the scheme"),
    EXTRA_FIELD_PRESENT("extra field present"),
    GAP_BETWEEN_ENTRIES("gap between entries"),
    GRANULE_OUT_OF_ORDER("granule positions out of order"),
    INVALID_MANIFEST("invalid manifest"),
    INVALID_OGG_STREAM("invalid ogg stream"),
    INVALID_OPUS_HEAD("invalid opus head"),
    INVALID_OPUS_PACKET("invalid opus packet"),
    INVALID_OPUS_TAGS("invalid opus tags"),
    INVALID_PAGE_CHECKSUM("invalid page checksum"),
    INVALID_REPORTER_TRACKS("invalid reporter tracks"),
    INVALID_SPEAKER_NAME("invalid speaker name"),
    LEADING_BYTES("leading bytes before first entry"),
    MANIFEST_NOT_FIRST("manifest not first"),
    MANIFEST_TOO_LARGE("manifest too large"),
    MISSING_TRACK("missing track"),
    OPUS_PACKET_TOO_LARGE("opus packet too large"),
    TOO_MANY_AUDIENCE_SAMPLES("too many audience samples"),
    TOO_MANY_MUTED_ATTEMPTS("too many muted attempts"),
    TOO_MANY_SPANS("too many spans"),
    TOO_MANY_TRACKS("too many tracks"),
    TRACK_COUNT_MISMATCH("track count does not match manifest"),
    TRAILING_BYTES("trailing bytes after central directory"),
    UNSUPPORTED_CHANNEL_COUNT("unsupported channel count"),
    UNSUPPORTED_ENTRY_FLAGS("unsupported entry flags"),
    UNSUPPORTED_SAMPLE_RATE("unsupported sample rate"),
    ZIP_COMMENT_PRESENT("zip comment present"),
    ZIP64_NOT_SUPPORTED("zip64 not supported");

    private final String text;

    VoiceRefusal(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
