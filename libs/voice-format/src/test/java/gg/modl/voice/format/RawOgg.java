package gg.modl.voice.format;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

final class RawOgg {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private int sequence;

    static RawOgg withHeaders(int channels) {
        RawOgg ogg = new RawOgg();
        ogg.page(OggOpusStream.FLAG_FIRST, 0, OpusHead.encode(channels));
        ogg.page(0, 0, OpusTags.encode());
        return ogg;
    }

    RawOgg page(int flags, long granule, byte[]... packets) {
        List<Integer> lacing = new ArrayList<>();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] packet : packets) {
            int remaining = packet.length;
            while (remaining >= 255) {
                lacing.add(255);
                remaining -= 255;
            }
            lacing.add(remaining);
            body.writeBytes(packet);
        }
        byte[] page = new byte[OggOpusStream.HEADER_BYTES + lacing.size() + body.size()];
        System.arraycopy(OggOpusStream.CAPTURE, 0, page, 0, 4);
        page[5] = (byte) flags;
        LittleEndian.putS64(page, 6, granule);
        LittleEndian.putU32(page, 14, 1);
        LittleEndian.putU32(page, 18, sequence++);
        page[26] = (byte) lacing.size();
        for (int i = 0; i < lacing.size(); i++) page[OggOpusStream.HEADER_BYTES + i] = (byte) (int) lacing.get(i);
        System.arraycopy(body.toByteArray(), 0, page, OggOpusStream.HEADER_BYTES + lacing.size(), body.size());
        LittleEndian.putU32(page, 22, OggCrc.update(0, page, 0, page.length) & 0xFFFFFFFFL);
        out.writeBytes(page);
        return this;
    }

    byte[] bytes() {
        return out.toByteArray();
    }

    static void rechecksum(byte[] ogg, int pageStart) {
        int segments = ogg[pageStart + 26] & 0xFF;
        int length = OggOpusStream.HEADER_BYTES + segments;
        for (int i = 0; i < segments; i++) length += ogg[pageStart + OggOpusStream.HEADER_BYTES + i] & 0xFF;
        LittleEndian.putU32(ogg, pageStart + 22, 0);
        LittleEndian.putU32(ogg, pageStart + 22, OggCrc.update(0, ogg, pageStart, length) & 0xFFFFFFFFL);
    }

    static int pageStart(byte[] ogg, int page) {
        int position = 0;
        for (int i = 0; i < page; i++) {
            int segments = ogg[position + 26] & 0xFF;
            int length = OggOpusStream.HEADER_BYTES + segments;
            for (int s = 0; s < segments; s++) length += ogg[position + OggOpusStream.HEADER_BYTES + s] & 0xFF;
            position += length;
        }
        return position;
    }
}
