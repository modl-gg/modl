package gg.modl.voice.format;

public final class VoiceLimits {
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
    public static final int MAX_TRANSCRIPT_CHARS_PER_SPEECH_SECOND = 40;

    private VoiceLimits() {
    }
}
