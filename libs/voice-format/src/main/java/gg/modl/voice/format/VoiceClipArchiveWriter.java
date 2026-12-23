package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoiceClipManifest;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

public final class VoiceClipArchiveWriter {
    private VoiceClipArchiveWriter() {
    }

    public static long write(OutputStream out, VoiceClipManifest manifest, List<byte[]> tracks) throws IOException {
        if (manifest.getTracksCount() != tracks.size()) throw new IllegalArgumentException("The manifest lists " + manifest.getTracksCount() + " tracks, not " + tracks.size());
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry(VoiceClipFormat.MANIFEST_ENTRY, manifest.toByteArray()));
        for (int i = 0; i < tracks.size(); i++) entries.add(new Entry(VoiceClipFormat.trackEntry(i), tracks.get(i)));
        long offset = 0;
        for (Entry entry : entries) {
            entry.offset = offset;
            offset += StoredZip.LOCAL_HEADER_BYTES + entry.name.length + entry.data.length;
        }
        long centralStart = offset;
        for (Entry entry : entries) offset += StoredZip.CENTRAL_HEADER_BYTES + entry.name.length;
        long size = offset + StoredZip.END_BYTES;
        if (size > VoiceLimits.MAX_COMPRESSED_BYTES) throw new VoiceFormatException(VoiceRefusal.ARCHIVE_TOO_LARGE);
        for (Entry entry : entries) {
            out.write(localHeader(entry));
            out.write(entry.data);
        }
        for (Entry entry : entries) out.write(centralHeader(entry));
        out.write(end(entries.size(), offset - centralStart, centralStart));
        return size;
    }

    public static long size(VoiceClipManifest manifest, List<byte[]> tracks) {
        long size = StoredZip.END_BYTES + entryOverhead(VoiceClipFormat.MANIFEST_ENTRY) + manifest.getSerializedSize();
        for (int i = 0; i < tracks.size(); i++) size += entryOverhead(VoiceClipFormat.trackEntry(i)) + tracks.get(i).length;
        return size;
    }

    private static long entryOverhead(String name) {
        return StoredZip.LOCAL_HEADER_BYTES + StoredZip.CENTRAL_HEADER_BYTES + 2L * name.length();
    }

    private static byte[] localHeader(Entry entry) {
        byte[] header = new byte[StoredZip.LOCAL_HEADER_BYTES + entry.name.length];
        LittleEndian.putU32(header, 0, StoredZip.LOCAL_SIGNATURE);
        LittleEndian.putU16(header, 4, StoredZip.VERSION_NEEDED);
        LittleEndian.putU16(header, 6, StoredZip.FLAGS);
        LittleEndian.putU16(header, 8, StoredZip.METHOD_STORED);
        LittleEndian.putU16(header, 10, StoredZip.TIME);
        LittleEndian.putU16(header, 12, StoredZip.DATE);
        LittleEndian.putU32(header, 14, entry.crc);
        LittleEndian.putU32(header, 18, entry.data.length);
        LittleEndian.putU32(header, 22, entry.data.length);
        LittleEndian.putU16(header, 26, entry.name.length);
        LittleEndian.putU16(header, 28, 0);
        System.arraycopy(entry.name, 0, header, StoredZip.LOCAL_HEADER_BYTES, entry.name.length);
        return header;
    }

    private static byte[] centralHeader(Entry entry) {
        byte[] header = new byte[StoredZip.CENTRAL_HEADER_BYTES + entry.name.length];
        LittleEndian.putU32(header, 0, StoredZip.CENTRAL_SIGNATURE);
        LittleEndian.putU16(header, 4, StoredZip.VERSION_MADE_BY);
        LittleEndian.putU16(header, 6, StoredZip.VERSION_NEEDED);
        LittleEndian.putU16(header, 8, StoredZip.FLAGS);
        LittleEndian.putU16(header, 10, StoredZip.METHOD_STORED);
        LittleEndian.putU16(header, 12, StoredZip.TIME);
        LittleEndian.putU16(header, 14, StoredZip.DATE);
        LittleEndian.putU32(header, 16, entry.crc);
        LittleEndian.putU32(header, 20, entry.data.length);
        LittleEndian.putU32(header, 24, entry.data.length);
        LittleEndian.putU16(header, 28, entry.name.length);
        LittleEndian.putU16(header, 30, 0);
        LittleEndian.putU16(header, 32, 0);
        LittleEndian.putU16(header, 34, 0);
        LittleEndian.putU16(header, 36, 0);
        LittleEndian.putU32(header, 38, 0);
        LittleEndian.putU32(header, 42, entry.offset);
        System.arraycopy(entry.name, 0, header, StoredZip.CENTRAL_HEADER_BYTES, entry.name.length);
        return header;
    }

    private static byte[] end(int entries, long centralSize, long centralStart) {
        byte[] end = new byte[StoredZip.END_BYTES];
        LittleEndian.putU32(end, 0, StoredZip.END_SIGNATURE);
        LittleEndian.putU16(end, 4, 0);
        LittleEndian.putU16(end, 6, 0);
        LittleEndian.putU16(end, 8, entries);
        LittleEndian.putU16(end, 10, entries);
        LittleEndian.putU32(end, 12, centralSize);
        LittleEndian.putU32(end, 16, centralStart);
        LittleEndian.putU16(end, 20, 0);
        return end;
    }

    private static final class Entry {
        private final byte[] name;
        private final byte[] data;
        private final long crc;
        private long offset;

        private Entry(String name, byte[] data) {
            this.name = name.getBytes(StandardCharsets.US_ASCII);
            this.data = data;
            CRC32 checksum = new CRC32();
            checksum.update(data, 0, data.length);
            this.crc = checksum.getValue();
        }
    }
}
