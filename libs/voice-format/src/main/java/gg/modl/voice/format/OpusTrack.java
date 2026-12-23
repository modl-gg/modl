package gg.modl.voice.format;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class OpusTrack {
    private final int channels;
    private final long samples;
    private final List<TimedPacket> packets;

    private OpusTrack(int channels, long samples, List<TimedPacket> packets) {
        this.channels = channels;
        this.samples = samples;
        this.packets = Collections.unmodifiableList(packets);
    }

    public static OpusTrack read(byte[] data, int offset, int length, int maxPacketBytes) throws VoiceFormatException {
        List<TimedPacket> packets = new ArrayList<>();
        OpusTrackInfo info = OggOpusReader.read(data, offset, length, maxPacketBytes, (startSample, source, packetOffset, packetLength) -> {
            byte[] copy = new byte[packetLength];
            System.arraycopy(source, packetOffset, copy, 0, packetLength);
            packets.add(new TimedPacket(startSample, OpusPacket.samples(copy, 0, packetLength), copy));
        });
        return new OpusTrack(info.channels(), info.samples(), packets);
    }

    public int channels() {
        return channels;
    }

    public long samples() {
        return samples;
    }

    public List<TimedPacket> packets() {
        return packets;
    }

    public static final class TimedPacket {
        private final long startSample;
        private final int samples;
        private final byte[] data;

        public TimedPacket(long startSample, int samples, byte[] data) {
            this.startSample = startSample;
            this.samples = samples;
            this.data = data;
        }

        public long startSample() {
            return startSample;
        }

        public long endSample() {
            return startSample + samples;
        }

        public int samples() {
            return samples;
        }

        public byte[] data() {
            return data;
        }
    }
}
