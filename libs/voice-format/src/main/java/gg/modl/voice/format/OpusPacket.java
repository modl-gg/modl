package gg.modl.voice.format;

public final class OpusPacket {
    public static final int MAX_FRAME_BYTES = 1275;
    public static final int MAX_PACKET_SAMPLES = 120 * VoiceClipFormat.SAMPLES_PER_MS;

    private static final int[] SILK_FRAME_SAMPLES = {480, 960, 1920, 2880};
    private static final int[] HYBRID_FRAME_SAMPLES = {480, 960};
    private static final int[] CELT_FRAME_SAMPLES = {120, 240, 480, 960};
    private static final int CODE_MASK = 0x03;
    private static final int STEREO_BIT = 0x04;
    private static final int FRAME_COUNT_MASK = 0x3F;
    private static final int VBR_BIT = 0x80;
    private static final int PADDING_BIT = 0x40;

    private OpusPacket() {
    }

    public static int frameSamples(int toc) {
        int config = (toc & 0xFF) >>> 3;
        if (config < 12) return SILK_FRAME_SAMPLES[config & 0x03];
        if (config < 16) return HYBRID_FRAME_SAMPLES[config & 0x01];
        return CELT_FRAME_SAMPLES[config & 0x03];
    }

    public static boolean stereo(int toc) {
        return (toc & STEREO_BIT) != 0;
    }

    public static int check(byte[] data, int offset, int length, int channels, int maxPacketBytes) throws VoiceFormatException {
        if (length > maxPacketBytes) throw new VoiceFormatException(VoiceRefusal.OPUS_PACKET_TOO_LARGE);
        int samples = samples(data, offset, length);
        if (channels == 1 && stereo(data[offset] & 0xFF)) throw invalid("stereo packet in a mono track");
        return samples;
    }

    public static int samples(byte[] data, int offset, int length) throws VoiceFormatException {
        if (length < 1) throw invalid("empty packet");
        int toc = data[offset] & 0xFF;
        int frames = frameCount(data, offset, length, toc);
        int samples = frames * frameSamples(toc);
        if (samples > MAX_PACKET_SAMPLES) throw invalid("longer than 120 ms");
        return samples;
    }

    private static int frameCount(byte[] data, int offset, int length, int toc) throws VoiceFormatException {
        int payload = length - 1;
        switch (toc & CODE_MASK) {
            case 0:
                requireFrame(payload);
                return 1;
            case 1:
                if (payload % 2 != 0) throw invalid("odd payload for two equal frames");
                requireFrame(payload / 2);
                return 2;
            case 2:
                twoFrames(data, offset + 1, payload);
                return 2;
            default:
                return codeThree(data, offset, length);
        }
    }

    private static void twoFrames(byte[] data, int position, int payload) throws VoiceFormatException {
        int[] coded = frameLength(data, position, payload);
        int first = coded[0];
        int remaining = payload - coded[1];
        if (first > remaining) throw invalid("first frame longer than the packet");
        requireFrame(first);
        requireFrame(remaining - first);
    }

    private static int codeThree(byte[] data, int offset, int length) throws VoiceFormatException {
        if (length < 2) throw invalid("missing frame count");
        int header = data[offset + 1] & 0xFF;
        int frames = header & FRAME_COUNT_MASK;
        if (frames == 0) throw invalid("zero frames");
        if (frames * frameSamples(data[offset] & 0xFF) > MAX_PACKET_SAMPLES) throw invalid("longer than 120 ms");
        int position = offset + 2;
        int end = offset + length;
        int padding = 0;
        if ((header & PADDING_BIT) != 0) {
            while (true) {
                if (position >= end) throw invalid("truncated padding length");
                int value = data[position++] & 0xFF;
                padding += value == 255 ? 254 : value;
                if (value != 255) break;
            }
        }
        int available = end - position - padding;
        if (available < 0) throw invalid("padding longer than the packet");
        if ((header & VBR_BIT) == 0) {
            if (available % frames != 0) throw invalid("uneven constant bitrate frames");
            requireFrame(available / frames);
            return frames;
        }
        int lengths = 0;
        for (int i = 0; i < frames - 1; i++) {
            int[] coded = frameLength(data, position, end - position - padding);
            position += coded[1];
            available -= coded[1];
            requireFrame(coded[0]);
            lengths += coded[0];
        }
        if (lengths > available) throw invalid("frames longer than the packet");
        requireFrame(available - lengths);
        return frames;
    }

    private static int[] frameLength(byte[] data, int position, int remaining) throws VoiceFormatException {
        if (remaining < 1) throw invalid("missing frame length");
        int first = data[position] & 0xFF;
        if (first < 252) return new int[] {first, 1};
        if (remaining < 2) throw invalid("truncated frame length");
        return new int[] {(data[position + 1] & 0xFF) * 4 + first, 2};
    }

    private static void requireFrame(int bytes) throws VoiceFormatException {
        if (bytes > MAX_FRAME_BYTES) throw invalid("frame longer than 1275 bytes");
    }

    private static VoiceFormatException invalid(String detail) {
        return new VoiceFormatException(VoiceRefusal.INVALID_OPUS_PACKET, detail);
    }
}
