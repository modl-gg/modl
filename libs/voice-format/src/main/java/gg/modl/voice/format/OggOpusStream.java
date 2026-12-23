package gg.modl.voice.format;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class OggOpusStream {
    static final int FLAG_CONTINUED = 0x01;
    static final int FLAG_FIRST = 0x02;
    static final int FLAG_LAST = 0x04;
    static final int HEADER_BYTES = 27;
    static final int MAX_SEGMENTS = 255;
    static final byte[] CAPTURE = "OggS".getBytes(StandardCharsets.US_ASCII);
    static final long NO_GRANULE = -1L;

    private static final long PAGE_SAMPLES = VoiceClipFormat.SAMPLE_RATE;
    private static final int MAX_PACKET_BYTES = VoiceLimits.MAX_PLASMO_PACKET_BYTES;

    private final OutputStream out;
    private final int serial;
    private final int channels;
    private final ByteArrayOutputStream body = new ByteArrayOutputStream();
    private final byte[] segments = new byte[MAX_SEGMENTS];
    private int segmentCount;
    private int sequence;
    private long granule;
    private long pageStartGranule;
    private int pendingSilence;
    private boolean finished;

    public OggOpusStream(OutputStream out, int serial, int channels) throws IOException {
        this.out = out;
        this.serial = serial;
        this.channels = channels;
        byte[] head = OpusHead.encode(channels);
        writeSinglePacketPage(head, FLAG_FIRST);
        writeSinglePacketPage(OpusTags.encode(), 0);
    }

    public int channels() {
        return channels;
    }

    public long granule() {
        return granule + (long) pendingSilence * OpusSilence.FRAME_SAMPLES;
    }

    public int append(byte[] data, int offset, int length) throws IOException {
        if (length > MAX_PACKET_BYTES) throw new VoiceFormatException(VoiceRefusal.OPUS_PACKET_TOO_LARGE);
        int samples = OpusPacket.samples(data, offset, length);
        flushSilence();
        addPacket(data, offset, length, samples);
        return samples;
    }

    public void appendSilence(int frames) throws IOException {
        if (frames < 0) throw new IllegalArgumentException("frames " + frames);
        pendingSilence += frames;
    }

    public long finish() throws IOException {
        if (finished) return granule;
        flushSilence();
        writePage(FLAG_LAST, segmentCount == 0 ? NO_GRANULE : granule);
        finished = true;
        return granule;
    }

    private void flushSilence() throws IOException {
        while (pendingSilence > 0) {
            int frames = Math.min(OpusSilence.MAX_FRAMES_PER_PACKET, pendingSilence);
            byte[] packet = OpusSilence.packet(channels, frames);
            addPacket(packet, 0, packet.length, frames * OpusSilence.FRAME_SAMPLES);
            pendingSilence -= frames;
        }
    }

    private void addPacket(byte[] data, int offset, int length, int samples) throws IOException {
        if (finished) throw new IllegalStateException("The stream is finished");
        int needed = length / 255 + 1;
        if (segmentCount > 0 && (segmentCount + needed > MAX_SEGMENTS || granule - pageStartGranule >= PAGE_SAMPLES)) {
            writePage(0, granule);
        }
        int remaining = length;
        while (remaining >= 255) {
            segments[segmentCount++] = (byte) 255;
            remaining -= 255;
        }
        segments[segmentCount++] = (byte) remaining;
        body.write(data, offset, length);
        granule += samples;
    }

    private void writeSinglePacketPage(byte[] packet, int flags) throws IOException {
        addHeaderPacket(packet);
        writePage(flags, 0L);
    }

    private void addHeaderPacket(byte[] packet) {
        int remaining = packet.length;
        while (remaining >= 255) {
            segments[segmentCount++] = (byte) 255;
            remaining -= 255;
        }
        segments[segmentCount++] = (byte) remaining;
        body.write(packet, 0, packet.length);
    }

    private void writePage(int flags, long pageGranule) throws IOException {
        byte[] page = new byte[HEADER_BYTES + segmentCount + body.size()];
        System.arraycopy(CAPTURE, 0, page, 0, CAPTURE.length);
        page[4] = 0;
        page[5] = (byte) flags;
        LittleEndian.putS64(page, 6, pageGranule);
        LittleEndian.putU32(page, 14, serial & 0xFFFFFFFFL);
        LittleEndian.putU32(page, 18, sequence & 0xFFFFFFFFL);
        page[26] = (byte) segmentCount;
        System.arraycopy(segments, 0, page, HEADER_BYTES, segmentCount);
        byte[] bytes = body.toByteArray();
        System.arraycopy(bytes, 0, page, HEADER_BYTES + segmentCount, bytes.length);
        LittleEndian.putU32(page, 22, OggCrc.update(0, page, 0, page.length) & 0xFFFFFFFFL);
        out.write(page);
        sequence++;
        segmentCount = 0;
        body.reset();
        pageStartGranule = granule;
    }
}
