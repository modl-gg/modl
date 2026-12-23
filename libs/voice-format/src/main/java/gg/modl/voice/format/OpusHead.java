package gg.modl.voice.format;

import java.nio.charset.StandardCharsets;

public final class OpusHead {
    public static final int VERSION = 1;
    public static final int PRE_SKIP = 0;
    public static final int OUTPUT_GAIN = 0;
    public static final int MAPPING_FAMILY = 0;

    private static final byte[] MAGIC = "OpusHead".getBytes(StandardCharsets.US_ASCII);
    private static final int LENGTH = 19;

    private OpusHead() {
    }

    public static byte[] encode(int channels) {
        requireChannels(channels);
        byte[] head = new byte[LENGTH];
        System.arraycopy(MAGIC, 0, head, 0, MAGIC.length);
        head[8] = VERSION;
        head[9] = (byte) channels;
        LittleEndian.putU16(head, 10, PRE_SKIP);
        LittleEndian.putU32(head, 12, VoiceClipFormat.SAMPLE_RATE);
        LittleEndian.putU16(head, 16, OUTPUT_GAIN);
        head[18] = MAPPING_FAMILY;
        return head;
    }

    public static int channels(byte[] data, int offset, int length) throws VoiceFormatException {
        if (length != LENGTH || !startsWith(data, offset, MAGIC)) throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_HEAD);
        int channels = data[offset + 9] & 0xFF;
        if (channels != 1 && channels != 2) throw new VoiceFormatException(VoiceRefusal.UNSUPPORTED_CHANNEL_COUNT);
        boolean expected = (data[offset + 8] & 0xFF) == VERSION
                && LittleEndian.u16(data, offset + 10) == PRE_SKIP
                && LittleEndian.u32(data, offset + 12) == VoiceClipFormat.SAMPLE_RATE
                && LittleEndian.u16(data, offset + 16) == OUTPUT_GAIN
                && (data[offset + 18] & 0xFF) == MAPPING_FAMILY;
        if (!expected) throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_HEAD);
        return channels;
    }

    static boolean startsWith(byte[] data, int offset, byte[] magic) {
        if (data.length - offset < magic.length) return false;
        for (int i = 0; i < magic.length; i++) {
            if (data[offset + i] != magic[i]) return false;
        }
        return true;
    }

    private static void requireChannels(int channels) {
        if (channels != 1 && channels != 2) throw new IllegalArgumentException("channels " + channels);
    }
}
