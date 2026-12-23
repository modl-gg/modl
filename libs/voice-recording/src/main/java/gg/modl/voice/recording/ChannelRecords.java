package gg.modl.voice.recording;

final class ChannelRecords implements RecordVisitor {
    private final int channels;
    private final RecordVisitor next;

    ChannelRecords(int channels, RecordVisitor next) {
        this.channels = channels;
        this.next = next;
    }

    static int channelsOf(int flags) {
        return VoicePacketFlags.has(flags, VoicePacketFlags.STEREO) ? 2 : 1;
    }

    @Override
    public void record(long arrivalMs, int flags, byte[] data, int offset, int length) {
        if (channelsOf(flags) == channels) next.record(arrivalMs, flags, data, offset, length);
    }
}
