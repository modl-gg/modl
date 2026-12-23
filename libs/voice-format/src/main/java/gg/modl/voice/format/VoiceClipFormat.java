package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoicePluginKind;

public final class VoiceClipFormat {
    public static final int FORMAT_VERSION = 1;
    public static final String FILE_EXTENSION = ".modlvoice";
    public static final String MANIFEST_ENTRY = "clip.binpb";
    public static final int SAMPLE_RATE = 48_000;
    public static final int SAMPLES_PER_MS = SAMPLE_RATE / 1000;
    public static final int DURATION_TOLERANCE_MS = 100;

    private static final String TRACK_PREFIX = "tracks/";
    private static final String TRACK_SUFFIX = ".opus";

    private VoiceClipFormat() {
    }

    public static String trackEntry(int index) {
        return TRACK_PREFIX + index + TRACK_SUFFIX;
    }

    public static int trackIndexOf(String entryName) {
        if (!entryName.startsWith(TRACK_PREFIX) || !entryName.endsWith(TRACK_SUFFIX)) return -1;
        String digits = entryName.substring(TRACK_PREFIX.length(), entryName.length() - TRACK_SUFFIX.length());
        if (digits.isEmpty() || digits.length() > 2 || (digits.length() > 1 && digits.charAt(0) == '0')) return -1;
        int index = 0;
        for (int i = 0; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') return -1;
            index = index * 10 + (c - '0');
        }
        return index < VoiceLimits.MAX_TRACKS ? index : -1;
    }

    public static boolean inScheme(String entryName) {
        return MANIFEST_ENTRY.equals(entryName) || trackIndexOf(entryName) >= 0;
    }

    public static int maxPacketBytes(VoicePluginKind kind) {
        return kind == VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE ? VoiceLimits.MAX_PLASMO_PACKET_BYTES : VoiceLimits.MAX_SVC_PACKET_BYTES;
    }

    public static long samplesToMs(long samples) {
        return samples / SAMPLES_PER_MS;
    }
}
