package gg.modl.voice.format;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class OggOpusTrackWriter {
    public static final int JITTER_SLOTS = 2;
    public static final int BURST_MS = 500;

    private static final long GAP_FILL_SAMPLES = 40L * VoiceClipFormat.SAMPLES_PER_MS;
    private static final int MAX_BURST_PACKETS = 25;
    private static final long MAX_BURST_SAMPLES = (long) BURST_MS * VoiceClipFormat.SAMPLES_PER_MS;
    private static final long OVERRUN_SAMPLES = 80L * VoiceClipFormat.SAMPLES_PER_MS;

    private final OggOpusStream stream;
    private final long clipSamples;
    private final int maxPacketBytes;
    private final List<HeldPacket> burst = new ArrayList<>();
    private long burstSamples;
    private long burstFirstTarget;
    private long burstLastTarget;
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
            samples = OpusPacket.check(data, offset, length, stream.channels(), maxPacketBytes);
        } catch (VoiceFormatException invalid) {
            invalidPackets++;
            return false;
        }
        long target = Math.max(0L, arrivalMs) * VoiceClipFormat.SAMPLES_PER_MS;
        if (joinsBurst(target, samples)) {
            hold(target, Arrays.copyOfRange(data, offset, offset + length), samples);
            return true;
        }
        writeBurst();
        long position = stream.granule();
        if (target - position > GAP_FILL_SAMPLES) {
            burstFirstTarget = target;
            hold(target, Arrays.copyOfRange(data, offset, offset + length), samples);
            return true;
        }
        if (position - target > (long) JITTER_SLOTS * OpusSilence.FRAME_SAMPLES) {
            droppedPackets++;
            return false;
        }
        return write(data, offset, length, samples);
    }

    public TrackTiming finish() throws IOException {
        writeBurst();
        long position = stream.granule();
        if (clipSamples - position >= OpusSilence.FRAME_SAMPLES) {
            stream.appendSilence((int) ((clipSamples - position) / OpusSilence.FRAME_SAMPLES));
        }
        long samples = stream.finish();
        return new TrackTiming(packets, droppedPackets, invalidPackets, samples);
    }

    private boolean joinsBurst(long target, int samples) {
        return !burst.isEmpty() && target - burstFirstTarget < burstSamples
                && burst.size() < MAX_BURST_PACKETS && burstSamples + samples <= MAX_BURST_SAMPLES;
    }

    private void hold(long target, byte[] data, int samples) {
        burst.add(new HeldPacket(data, samples));
        burstSamples += samples;
        burstLastTarget = target;
    }

    private void writeBurst() throws IOException {
        if (burst.isEmpty()) return;
        long spokenEarlier = Math.max(0L, burstSamples - burst.get(0).samples - (burstLastTarget - burstFirstTarget));
        long silence = burstFirstTarget - stream.granule() - spokenEarlier;
        if (silence > 0) stream.appendSilence((int) (silence / OpusSilence.FRAME_SAMPLES));
        for (HeldPacket held : burst) write(held.data, 0, held.data.length, held.samples);
        burst.clear();
        burstSamples = 0;
    }

    private boolean write(byte[] data, int offset, int length, int samples) throws IOException {
        if (stream.granule() + samples > clipSamples + OVERRUN_SAMPLES) {
            droppedPackets++;
            return false;
        }
        stream.append(data, offset, length);
        packets++;
        return true;
    }

    private static final class HeldPacket {
        private final byte[] data;
        private final int samples;

        private HeldPacket(byte[] data, int samples) {
            this.data = data;
            this.samples = samples;
        }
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
