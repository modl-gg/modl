package gg.modl.voice.format;

import java.io.IOException;
import java.io.OutputStream;

public final class OggOpusTrackWriter {
    public static final int JITTER_SLOTS = 2;

    private static final long GAP_FILL_SAMPLES = 40L * VoiceClipFormat.SAMPLES_PER_MS;
    private static final long OVERRUN_SAMPLES = 80L * VoiceClipFormat.SAMPLES_PER_MS;

    private final OggOpusStream stream;
    private final long clipSamples;
    private final int maxPacketBytes;
    private int packets;
    private int droppedPackets;
    private int invalidPackets;

    public OggOpusTrackWriter(OutputStream out, int serial, int channels, long clipDurationMs, int maxPacketBytes) throws IOException {
        this.stream = new OggOpusStream(out, serial, channels);
        this.clipSamples = clipDurationMs * VoiceClipFormat.SAMPLES_PER_MS;
        this.maxPacketBytes = maxPacketBytes;
    }

    public boolean packet(long arrivalMs, byte[] data, int offset, int length) throws IOException {
        int samples;
        try {
            if (length > maxPacketBytes) throw new VoiceFormatException(VoiceRefusal.OPUS_PACKET_TOO_LARGE);
            samples = OpusPacket.samples(data, offset, length);
        } catch (VoiceFormatException invalid) {
            invalidPackets++;
            return false;
        }
        long target = Math.max(0L, arrivalMs) * VoiceClipFormat.SAMPLES_PER_MS;
        long position = stream.granule();
        if (target - position > GAP_FILL_SAMPLES) {
            stream.appendSilence((int) ((target - position) / OpusSilence.FRAME_SAMPLES));
            position = stream.granule();
        } else if (position - target > (long) JITTER_SLOTS * OpusSilence.FRAME_SAMPLES) {
            droppedPackets++;
            return false;
        }
        if (position + samples > clipSamples + OVERRUN_SAMPLES) {
            droppedPackets++;
            return false;
        }
        stream.append(data, offset, length);
        packets++;
        return true;
    }

    public TrackTiming finish() throws IOException {
        long position = stream.granule();
        if (clipSamples - position >= OpusSilence.FRAME_SAMPLES) {
            stream.appendSilence((int) ((clipSamples - position) / OpusSilence.FRAME_SAMPLES));
        }
        long samples = stream.finish();
        return new TrackTiming(packets, droppedPackets, invalidPackets, samples);
    }

    public static final class TrackTiming {
        private final int packets;
        private final int droppedPackets;
        private final int invalidPackets;
        private final long samples;

        TrackTiming(int packets, int droppedPackets, int invalidPackets, long samples) {
            this.packets = packets;
            this.droppedPackets = droppedPackets;
            this.invalidPackets = invalidPackets;
            this.samples = samples;
        }

        public int packets() {
            return packets;
        }

        public int droppedPackets() {
            return droppedPackets;
        }

        public int invalidPackets() {
            return invalidPackets;
        }

        public long samples() {
            return samples;
        }

        public long durationMs() {
            return VoiceClipFormat.samplesToMs(samples);
        }
    }
}
