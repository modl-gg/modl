package gg.modl.voice.format;

public final class OpusSilence {
    public static final int FRAME_SAMPLES = 20 * VoiceClipFormat.SAMPLES_PER_MS;
    public static final int MAX_FRAMES_PER_PACKET = 6;

    private static final int SILENT_TOC = 0xF8;
    private static final int STEREO_BIT = 0x04;
    private static final int CODE_THREE = 0x03;
    private static final byte[] SILENT_FRAME = {(byte) 0xFF, (byte) 0xFE};

    private OpusSilence() {
    }

    public static byte[] packet20ms() {
        return packet(1, 1);
    }

    public static byte[] packet(int channels, int frames) {
        if (frames < 1 || frames > MAX_FRAMES_PER_PACKET) throw new IllegalArgumentException("frames " + frames);
        int toc = SILENT_TOC | (channels == 2 ? STEREO_BIT : 0);
        if (frames == 1) return new byte[] {(byte) toc, SILENT_FRAME[0], SILENT_FRAME[1]};
        byte[] packet = new byte[2 + frames * SILENT_FRAME.length];
        packet[0] = (byte) (toc | CODE_THREE);
        packet[1] = (byte) frames;
        for (int i = 0; i < frames; i++) {
            packet[2 + i * 2] = SILENT_FRAME[0];
            packet[3 + i * 2] = SILENT_FRAME[1];
        }
        return packet;
    }
}
