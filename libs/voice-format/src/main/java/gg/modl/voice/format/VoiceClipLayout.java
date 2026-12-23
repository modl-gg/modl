package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoiceClipManifest;

import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

public final class VoiceClipLayout {
    private final byte[][] names;
    private final byte[] manifest;
    private final int[] sizes;
    private final long[] crcs;
    private final long[] offsets;
    private final long centralStart;
    private final long size;

    private VoiceClipLayout(byte[] manifest, int[] trackSizes, long[] trackCrcs) {
        int entries = trackSizes.length + 1;
        this.manifest = manifest;
        this.names = new byte[entries][];
        this.sizes = new int[entries];
        this.crcs = new long[entries];
        this.offsets = new long[entries];
        names[0] = ascii(VoiceClipFormat.MANIFEST_ENTRY);
        sizes[0] = manifest.length;
        crcs[0] = crc(manifest);
        for (int i = 0; i < trackSizes.length; i++) {
            names[i + 1] = ascii(VoiceClipFormat.trackEntry(i));
            sizes[i + 1] = trackSizes[i];
            crcs[i + 1] = trackCrcs[i];
        }
        long offset = 0;
        for (int i = 0; i < entries; i++) {
            offsets[i] = offset;
            offset += StoredZip.LOCAL_HEADER_BYTES + names[i].length + (long) sizes[i];
        }
        this.centralStart = offset;
        for (int i = 0; i < entries; i++) offset += StoredZip.CENTRAL_HEADER_BYTES + names[i].length;
        this.size = offset + StoredZip.END_BYTES;
    }

    public static VoiceClipLayout of(VoiceClipManifest manifest, int[] trackSizes, long[] trackCrcs) {
        if (manifest.getTracksCount() != trackSizes.length || trackSizes.length != trackCrcs.length) {
            throw new IllegalArgumentException("The manifest lists " + manifest.getTracksCount() + " tracks, not " + trackSizes.length);
        }
        return new VoiceClipLayout(manifest.toByteArray(), trackSizes.clone(), trackCrcs.clone());
    }

    public long size() {
        return size;
    }

    public int trackOffset(int index) {
        return (int) offsets[index + 1] + StoredZip.LOCAL_HEADER_BYTES + names[index + 1].length;
    }

    public int trackSize(int index) {
        return sizes[index + 1];
    }

    public long trackCrc(int index) {
        return crcs[index + 1];
    }

    public byte[] allocate() throws VoiceFormatException {
        if (size > VoiceLimits.MAX_COMPRESSED_BYTES) throw new VoiceFormatException(VoiceRefusal.ARCHIVE_TOO_LARGE);
        byte[] archive = new byte[(int) size];
        for (int i = 0; i < names.length; i++) localHeader(archive, i);
        System.arraycopy(manifest, 0, archive, (int) offsets[0] + StoredZip.LOCAL_HEADER_BYTES + names[0].length, manifest.length);
        int position = (int) centralStart;
        for (int i = 0; i < names.length; i++) position = centralHeader(archive, position, i);
        end(archive, position);
        return archive;
    }

    private void localHeader(byte[] archive, int entry) {
        int at = (int) offsets[entry];
        LittleEndian.putU32(archive, at, StoredZip.LOCAL_SIGNATURE);
        LittleEndian.putU16(archive, at + 4, StoredZip.VERSION_NEEDED);
        LittleEndian.putU16(archive, at + 6, StoredZip.FLAGS);
        LittleEndian.putU16(archive, at + 8, StoredZip.METHOD_STORED);
        LittleEndian.putU16(archive, at + 10, StoredZip.TIME);
        LittleEndian.putU16(archive, at + 12, StoredZip.DATE);
        LittleEndian.putU32(archive, at + 14, crcs[entry]);
        LittleEndian.putU32(archive, at + 18, sizes[entry]);
        LittleEndian.putU32(archive, at + 22, sizes[entry]);
        LittleEndian.putU16(archive, at + 26, names[entry].length);
        LittleEndian.putU16(archive, at + 28, 0);
        System.arraycopy(names[entry], 0, archive, at + StoredZip.LOCAL_HEADER_BYTES, names[entry].length);
    }

    private int centralHeader(byte[] archive, int at, int entry) {
        LittleEndian.putU32(archive, at, StoredZip.CENTRAL_SIGNATURE);
        LittleEndian.putU16(archive, at + 4, StoredZip.VERSION_MADE_BY);
        LittleEndian.putU16(archive, at + 6, StoredZip.VERSION_NEEDED);
        LittleEndian.putU16(archive, at + 8, StoredZip.FLAGS);
        LittleEndian.putU16(archive, at + 10, StoredZip.METHOD_STORED);
        LittleEndian.putU16(archive, at + 12, StoredZip.TIME);
        LittleEndian.putU16(archive, at + 14, StoredZip.DATE);
        LittleEndian.putU32(archive, at + 16, crcs[entry]);
        LittleEndian.putU32(archive, at + 20, sizes[entry]);
        LittleEndian.putU32(archive, at + 24, sizes[entry]);
        LittleEndian.putU16(archive, at + 28, names[entry].length);
        LittleEndian.putU16(archive, at + 30, 0);
        LittleEndian.putU16(archive, at + 32, 0);
        LittleEndian.putU16(archive, at + 34, 0);
        LittleEndian.putU16(archive, at + 36, 0);
        LittleEndian.putU32(archive, at + 38, 0);
        LittleEndian.putU32(archive, at + 42, offsets[entry]);
        System.arraycopy(names[entry], 0, archive, at + StoredZip.CENTRAL_HEADER_BYTES, names[entry].length);
        return at + StoredZip.CENTRAL_HEADER_BYTES + names[entry].length;
    }

    private void end(byte[] archive, int at) {
        LittleEndian.putU32(archive, at, StoredZip.END_SIGNATURE);
        LittleEndian.putU16(archive, at + 4, 0);
        LittleEndian.putU16(archive, at + 6, 0);
        LittleEndian.putU16(archive, at + 8, names.length);
        LittleEndian.putU16(archive, at + 10, names.length);
        LittleEndian.putU32(archive, at + 12, at - centralStart);
        LittleEndian.putU32(archive, at + 16, centralStart);
        LittleEndian.putU16(archive, at + 20, 0);
    }

    static long crc(byte[] data) {
        CRC32 checksum = new CRC32();
        checksum.update(data, 0, data.length);
        return checksum.getValue();
    }

    private static byte[] ascii(String name) {
        return name.getBytes(StandardCharsets.US_ASCII);
    }
}
