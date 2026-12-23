package gg.modl.voice.format;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

final class RawZip {
    private final List<Entry> entries = new ArrayList<>();
    private byte[] comment = new byte[0];

    RawZip add(String name, byte[] data) {
        entries.add(new Entry(name, data));
        return this;
    }

    Entry last() {
        return entries.get(entries.size() - 1);
    }

    RawZip comment(String text) {
        comment = text.getBytes(StandardCharsets.US_ASCII);
        return this;
    }

    byte[] bytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        for (Entry entry : entries) {
            offsets.add(out.size());
            out.writeBytes(entry.header(true, 0));
            out.writeBytes(entry.data);
        }
        int centralStart = out.size();
        for (int i = 0; i < entries.size(); i++) out.writeBytes(entries.get(i).header(false, offsets.get(i)));
        int centralSize = out.size() - centralStart;
        byte[] end = new byte[StoredZip.END_BYTES + comment.length];
        LittleEndian.putU32(end, 0, StoredZip.END_SIGNATURE);
        LittleEndian.putU16(end, 8, entries.size());
        LittleEndian.putU16(end, 10, entries.size());
        LittleEndian.putU32(end, 12, centralSize);
        LittleEndian.putU32(end, 16, centralStart);
        LittleEndian.putU16(end, 20, comment.length);
        System.arraycopy(comment, 0, end, StoredZip.END_BYTES, comment.length);
        out.writeBytes(end);
        return out.toByteArray();
    }

    static final class Entry {
        final byte[] name;
        final byte[] data;
        int versionNeeded = StoredZip.VERSION_NEEDED;
        int flags = StoredZip.FLAGS;
        int method = StoredZip.METHOD_STORED;
        byte[] extra = new byte[0];

        Entry(String name, byte[] data) {
            this.name = name.getBytes(StandardCharsets.US_ASCII);
            this.data = data;
        }

        private byte[] header(boolean local, int offset) {
            int fixed = local ? StoredZip.LOCAL_HEADER_BYTES : StoredZip.CENTRAL_HEADER_BYTES;
            byte[] header = new byte[fixed + name.length + extra.length];
            CRC32 crc = new CRC32();
            crc.update(data, 0, data.length);
            int base = local ? 4 : 6;
            LittleEndian.putU32(header, 0, local ? StoredZip.LOCAL_SIGNATURE : StoredZip.CENTRAL_SIGNATURE);
            if (!local) LittleEndian.putU16(header, 4, StoredZip.VERSION_MADE_BY);
            LittleEndian.putU16(header, base, versionNeeded);
            LittleEndian.putU16(header, base + 2, flags);
            LittleEndian.putU16(header, base + 4, method);
            LittleEndian.putU16(header, base + 6, StoredZip.TIME);
            LittleEndian.putU16(header, base + 8, StoredZip.DATE);
            LittleEndian.putU32(header, base + 10, crc.getValue());
            LittleEndian.putU32(header, base + 14, data.length);
            LittleEndian.putU32(header, base + 18, data.length);
            LittleEndian.putU16(header, base + 22, name.length);
            LittleEndian.putU16(header, base + 24, extra.length);
            if (!local) LittleEndian.putU32(header, 42, offset);
            System.arraycopy(name, 0, header, fixed, name.length);
            System.arraycopy(extra, 0, header, fixed + name.length, extra.length);
            return header;
        }
    }
}
