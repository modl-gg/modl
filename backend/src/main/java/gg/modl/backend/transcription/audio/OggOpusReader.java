package gg.modl.backend.transcription.audio;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class OggOpusReader {
    public static final int MAX_PACKETS = 200_000;
    public static final int MAX_PACKET_BYTES = 64 * 1024;
    private static final int PAGE_HEADER_BYTES = 27;
    private static final int OPUS_RATE = 48_000;
    private static final byte[] CAPTURE = "OggS".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] OPUS_HEAD = "OpusHead".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] OPUS_TAGS = "OpusTags".getBytes(StandardCharsets.US_ASCII);

    private OggOpusReader() {
    }

    public static OggOpusStream read(byte[] file) throws AudioFormatException {
        ByteBuffer buffer = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        List<byte[]> packets = new ArrayList<>();
        ByteArrayOutputStream partial = new ByteArrayOutputStream();
        int serial = 0;
        boolean first = true;
        long lastGranule = 0;
        while (buffer.remaining() > 0) {
            if (buffer.remaining() < PAGE_HEADER_BYTES || !startsWith(buffer, CAPTURE)) {
                throw new AudioFormatException("not an Ogg page");
            }
            int start = buffer.position();
            if (buffer.get(start + 4) != 0) {
                throw new AudioFormatException("unsupported Ogg version");
            }
            long granule = buffer.getLong(start + 6);
            int pageSerial = buffer.getInt(start + 14);
            int segments = buffer.get(start + 26) & 0xFF;
            if (first) {
                serial = pageSerial;
                first = false;
            } else if (pageSerial != serial) {
                throw new AudioFormatException("more than one logical stream");
            }
            if (buffer.remaining() < PAGE_HEADER_BYTES + segments) {
                throw new AudioFormatException("truncated Ogg page");
            }
            int lacing = start + PAGE_HEADER_BYTES;
            int data = lacing + segments;
            int bodyLength = 0;
            for (int index = 0; index < segments; index++) {
                bodyLength += buffer.get(lacing + index) & 0xFF;
            }
            if (file.length - data < bodyLength) {
                throw new AudioFormatException("truncated Ogg page");
            }
            int offset = data;
            for (int index = 0; index < segments; index++) {
                int size = buffer.get(lacing + index) & 0xFF;
                partial.write(file, offset, size);
                offset += size;
                if (partial.size() > MAX_PACKET_BYTES) {
                    throw new AudioFormatException("Opus packet too large");
                }
                if (size < 255) {
                    packets.add(partial.toByteArray());
                    partial.reset();
                    if (packets.size() > MAX_PACKETS) {
                        throw new AudioFormatException("too many Opus packets");
                    }
                }
            }
            if (granule >= 0) {
                lastGranule = granule;
            }
            buffer.position(data + bodyLength);
        }
        return stream(packets, lastGranule);
    }

    private static OggOpusStream stream(List<byte[]> packets, long lastGranule) throws AudioFormatException {
        if (packets.size() < 2 || !startsWith(packets.get(0), OPUS_HEAD) || !startsWith(packets.get(1), OPUS_TAGS)) {
            throw new AudioFormatException("missing Opus headers");
        }
        byte[] head = packets.get(0);
        if (head.length < 19) {
            throw new AudioFormatException("short OpusHead");
        }
        ByteBuffer header = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        int channels = head[9] & 0xFF;
        int preSkip = header.getShort(10) & 0xFFFF;
        int mapping = head[18] & 0xFF;
        if (channels < 1 || channels > 2 || mapping != 0) {
            throw new AudioFormatException("unsupported Opus channel layout");
        }
        long samples = Math.max(0, lastGranule - preSkip);
        return new OggOpusStream(channels, preSkip, packets.subList(2, packets.size()), samples * 1000 / OPUS_RATE);
    }

    private static boolean startsWith(ByteBuffer buffer, byte[] prefix) {
        if (buffer.remaining() < prefix.length) {
            return false;
        }
        for (int index = 0; index < prefix.length; index++) {
            if (buffer.get(buffer.position() + index) != prefix[index]) {
                return false;
            }
        }
        return true;
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        return startsWith(ByteBuffer.wrap(bytes), prefix);
    }
}
