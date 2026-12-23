package gg.modl.voice.format;

public final class VoiceLimits {
    private static final int UINT32_FIELD_BYTES = 6;
    private static final int NESTED_FIELD_HEADER_BYTES = 4;
    private static final int UUID_FIELD_BYTES = 38;
    private static final int SPEAKER_NAME_FIELD_BYTES = 18;
    private static final int BOOL_FIELD_BYTES = 2;
    private static final int FIXED64_FIELD_BYTES = 9;
    private static final int MANIFEST_HEADER_ALLOWANCE_BYTES = 1024;
    private static final int TRACK_FIELDS = 7;
    private static final int AUDIENCE_FIELDS = 4;
    private static final int MUTED_ATTEMPT_FIELDS = 3;
    private static final int MAX_SPAN_BYTES = NESTED_FIELD_HEADER_BYTES + 2 * UINT32_FIELD_BYTES + BOOL_FIELD_BYTES + FIXED64_FIELD_BYTES;
    private static final int MAX_TRACK_FIELDS_BYTES = NESTED_FIELD_HEADER_BYTES + TRACK_FIELDS * UINT32_FIELD_BYTES + UUID_FIELD_BYTES + SPEAKER_NAME_FIELD_BYTES;
    private static final int MAX_AUDIENCE_SAMPLE_BYTES = NESTED_FIELD_HEADER_BYTES + AUDIENCE_FIELDS * UINT32_FIELD_BYTES;
    private static final int TARGET_AND_REPORTER_TRACKS = 2;
    private static final int MAX_MUTED_ATTEMPT_BYTES = NESTED_FIELD_HEADER_BYTES + MUTED_ATTEMPT_FIELDS * UINT32_FIELD_BYTES;

    public static final int MAX_AUDIENCE_SAMPLES = 512;
    public static final long MAX_COMPRESSED_BYTES = 8L * 1024 * 1024;
    public static final int MAX_DURATION_MS = 300_000;
    public static final int MAX_LISTENERS_PER_SAMPLE = 64;
    public static final int MAX_MUTED_ATTEMPTS = 256;
    public static final int MAX_PLASMO_PACKET_BYTES = 2048;
    public static final int MAX_SEGMENT_BYTES = 512 * 1024;
    public static final int MAX_SPANS_PER_TRACK = 2048;
    public static final int MAX_SVC_PACKET_BYTES = 1275;
    public static final int MAX_TRACKS = 16;
    public static final int MAX_CONTEXT_SPEAKERS = MAX_TRACKS - TARGET_AND_REPORTER_TRACKS;
    public static final int MAX_TRANSCRIPT_CHARS_PER_SPEECH_SECOND = 40;
    public static final int MAX_MANIFEST_BYTES = MAX_TRACKS * (MAX_SPANS_PER_TRACK * MAX_SPAN_BYTES + MAX_TRACK_FIELDS_BYTES)
            + MAX_AUDIENCE_SAMPLES * MAX_AUDIENCE_SAMPLE_BYTES + MAX_MUTED_ATTEMPTS * MAX_MUTED_ATTEMPT_BYTES + MANIFEST_HEADER_ALLOWANCE_BYTES;

    private VoiceLimits() {
    }
}
