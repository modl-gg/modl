package gg.modl.voice.format;

import java.nio.charset.StandardCharsets;

public final class OpusTags {
    public static final String VENDOR = "modl";
    public static final String ENCODER_COMMENT = "ENCODER=modl";

    private static final byte[] MAGIC = "OpusTags".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] ENCODED = encodeOnce();

    private OpusTags() {
    }

    public static byte[] encode() {
        return ENCODED.clone();
    }

    public static void check(byte[] data, int offset, int length) throws VoiceFormatException {
        if (length != ENCODED.length) throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_TAGS);
        for (int i = 0; i < length; i++) {
            if (data[offset + i] != ENCODED[i]) throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_TAGS);
        }
    }

    private static byte[] encodeOnce() {
        byte[] vendor = VENDOR.getBytes(StandardCharsets.US_ASCII);
        byte[] comment = ENCODER_COMMENT.getBytes(StandardCharsets.US_ASCII);
        byte[] tags = new byte[MAGIC.length + 4 + vendor.length + 4 + 4 + comment.length];
        int position = 0;
        System.arraycopy(MAGIC, 0, tags, position, MAGIC.length);
        position += MAGIC.length;
        LittleEndian.putU32(tags, position, vendor.length);
        position += 4;
        System.arraycopy(vendor, 0, tags, position, vendor.length);
        position += vendor.length;
        LittleEndian.putU32(tags, position, 1);
        position += 4;
        LittleEndian.putU32(tags, position, comment.length);
        position += 4;
        System.arraycopy(comment, 0, tags, position, comment.length);
        return tags;
    }
}
