package gg.modl.voice.format;

public final class VoicePacketFlags {
    public static final int NONE = 0;
    public static final int WHISPER = 1;
    public static final int ENCRYPTED = 1 << 1;
    public static final int STEREO = 1 << 2;

    private VoicePacketFlags() {
    }

    public static boolean has(int flags, int flag) {
        return (flags & flag) != 0;
    }

    public static int channels(int flags) {
        return has(flags, STEREO) ? 2 : 1;
    }
}
