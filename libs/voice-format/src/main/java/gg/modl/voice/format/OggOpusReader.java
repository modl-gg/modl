package gg.modl.voice.format;

import java.io.ByteArrayOutputStream;

public final class OggOpusReader {
    private static final byte[] ZERO_CRC = new byte[4];
    private static final int KNOWN_FLAGS = OggOpusStream.FLAG_CONTINUED | OggOpusStream.FLAG_FIRST | OggOpusStream.FLAG_LAST;

    public interface PacketSink {
        void packet(long startSample, byte[] data, int offset, int length) throws VoiceFormatException;
    }

    private final byte[] data;
    private final int end;
    private final int maxPacketBytes;
    private final PacketSink sink;
    private final ByteArrayOutputStream partial = new ByteArrayOutputStream();
    private boolean continuing;
    private int packetIndex;
    private int channels;
    private long samples;
    private int audioPackets;

    private OggOpusReader(byte[] data, int end, int maxPacketBytes, PacketSink sink) {
        this.data = data;
        this.end = end;
        this.maxPacketBytes = maxPacketBytes;
        this.sink = sink;
    }

    public static OpusTrackInfo read(byte[] data, int offset, int length, int maxPacketBytes, PacketSink sink) throws VoiceFormatException {
        if (offset < 0 || length < 0 || offset + length > data.length) throw new IllegalArgumentException("range outside the data");
        OggOpusReader reader = new OggOpusReader(data, offset + length, maxPacketBytes, sink);
        return reader.pages(offset);
    }

    private OpusTrackInfo pages(int start) throws VoiceFormatException {
        int position = start;
        long serial = 0;
        int sequence = 0;
        boolean ended = false;
        while (position < end) {
            if (ended) throw stream("a page after the last page");
            if (end - position < OggOpusStream.HEADER_BYTES || !OpusHead.startsWith(data, position, OggOpusStream.CAPTURE)) {
                throw stream("missing page capture pattern");
            }
            int flags = data[position + 5] & 0xFF;
            if (data[position + 4] != 0 || (flags & ~KNOWN_FLAGS) != 0) throw stream("unknown page version or flags");
            long granule = LittleEndian.s64(data, position + 6);
            long pageSerial = LittleEndian.u32(data, position + 14);
            long pageSequence = LittleEndian.u32(data, position + 18);
            int segmentCount = data[position + 26] & 0xFF;
            int bodyStart = position + OggOpusStream.HEADER_BYTES + segmentCount;
            if (bodyStart > end) throw stream("truncated segment table");
            int bodyLength = 0;
            for (int i = 0; i < segmentCount; i++) bodyLength += data[position + OggOpusStream.HEADER_BYTES + i] & 0xFF;
            int pageEnd = bodyStart + bodyLength;
            if (pageEnd > end) throw stream("truncated page");
            if (!checksumMatches(position, pageEnd)) throw new VoiceFormatException(VoiceRefusal.INVALID_PAGE_CHECKSUM);
            if (sequence == 0) serial = pageSerial;
            else if (pageSerial != serial) throw stream("a second logical stream");
            if (pageSequence != sequence) throw stream("page sequence out of order");
            boolean first = (flags & OggOpusStream.FLAG_FIRST) != 0;
            if (first != (sequence == 0)) throw stream("the first page flag is misplaced");
            if (((flags & OggOpusStream.FLAG_CONTINUED) != 0) != continuing) throw stream("the continued packet flag is misplaced");
            ended = (flags & OggOpusStream.FLAG_LAST) != 0;
            page(sequence, granule, position + OggOpusStream.HEADER_BYTES, segmentCount, bodyStart);
            sequence++;
            position = pageEnd;
        }
        if (!ended || continuing) throw stream("the stream has no last page");
        if (packetIndex < 2) throw stream("missing header packets");
        return new OpusTrackInfo(channels, samples, audioPackets, sequence);
    }

    private void page(int sequence, long granule, int lacing, int segmentCount, int bodyStart) throws VoiceFormatException {
        int packetStart = bodyStart;
        int packetLength = 0;
        boolean completedAny = false;
        int completedHeaders = 0;
        for (int i = 0; i < segmentCount; i++) {
            int segment = data[lacing + i] & 0xFF;
            packetLength += segment;
            if (segment == 255) continue;
            byte[] source = data;
            int sourceOffset = packetStart;
            int sourceLength = packetLength;
            if (continuing) {
                partial.write(data, packetStart, packetLength);
                source = partial.toByteArray();
                sourceOffset = 0;
                sourceLength = source.length;
                partial.reset();
                continuing = false;
            }
            if (packetIndex < 2) completedHeaders++;
            packet(sequence, source, sourceOffset, sourceLength);
            completedAny = true;
            packetStart += packetLength;
            packetLength = 0;
        }
        if (packetLength > 0) {
            partial.write(data, packetStart, packetLength);
            if (partial.size() > maxPacketBytes) throw new VoiceFormatException(VoiceRefusal.OPUS_PACKET_TOO_LARGE);
            continuing = true;
        }
        checkGranule(sequence, granule, completedAny, completedHeaders);
    }

    private void packet(int sequence, byte[] source, int offset, int length) throws VoiceFormatException {
        int index = packetIndex++;
        if (index == 0) {
            if (sequence != 0) throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_HEAD);
            channels = OpusHead.channels(source, offset, length);
            return;
        }
        if (index == 1) {
            if (sequence != 1) throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_TAGS);
            OpusTags.check(source, offset, length);
            return;
        }
        if (sequence < 2) throw stream("audio on a header page");
        if (length > maxPacketBytes) throw new VoiceFormatException(VoiceRefusal.OPUS_PACKET_TOO_LARGE);
        int packetSamples = OpusPacket.samples(source, offset, length);
        if (OpusPacket.stereo(source[offset] & 0xFF) && channels == 1) throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_PACKET, "stereo packet in a mono track");
        sink.packet(samples, source, offset, length);
        samples += packetSamples;
        audioPackets++;
    }

    private void checkGranule(int sequence, long granule, boolean completedAny, int completedHeaders) throws VoiceFormatException {
        if (sequence < 2) {
            if (completedHeaders != 1 || continuing) {
                throw new VoiceFormatException(sequence == 0 ? VoiceRefusal.INVALID_OPUS_HEAD : VoiceRefusal.INVALID_OPUS_TAGS);
            }
            if (granule != 0) throw new VoiceFormatException(VoiceRefusal.GRANULE_OUT_OF_ORDER);
            return;
        }
        long expected = completedAny ? samples : OggOpusStream.NO_GRANULE;
        if (granule != expected) throw new VoiceFormatException(VoiceRefusal.GRANULE_OUT_OF_ORDER);
    }

    private boolean checksumMatches(int pageStart, int pageEnd) {
        int crc = OggCrc.update(0, data, pageStart, 22);
        crc = OggCrc.update(crc, ZERO_CRC, 0, ZERO_CRC.length);
        crc = OggCrc.update(crc, data, pageStart + 26, pageEnd - pageStart - 26);
        return (crc & 0xFFFFFFFFL) == LittleEndian.u32(data, pageStart + 22);
    }

    private static VoiceFormatException stream(String detail) {
        return new VoiceFormatException(VoiceRefusal.INVALID_OGG_STREAM, detail);
    }
}
