package gg.modl.voice.format;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;

final class StoredZipReader {
    private final byte[] data;
    private final int length;

    private StoredZipReader(byte[] data, int length) {
        this.data = data;
        this.length = length;
    }

    static List<ArchiveEntry> entries(byte[] data, int length) throws VoiceFormatException {
        return new StoredZipReader(data, length).read();
    }

    private List<ArchiveEntry> read() throws VoiceFormatException {
        if (length < 4 || signature(0) != StoredZip.LOCAL_SIGNATURE) throw refused(VoiceRefusal.LEADING_BYTES);
        List<ArchiveEntry> entries = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int position = 0;
        while (position + 4 <= length && signature(position) == StoredZip.LOCAL_SIGNATURE) {
            ArchiveEntry entry = localEntry(position, entries.size(), names);
            entries.add(entry);
            position = entry.dataOffset() + entry.size();
        }
        if (position + 4 > length) throw refused(VoiceRefusal.ARCHIVE_TRUNCATED);
        long next = signature(position);
        if (next == StoredZip.ZIP64_END_SIGNATURE || next == StoredZip.ZIP64_LOCATOR_SIGNATURE) throw refused(VoiceRefusal.ZIP64_NOT_SUPPORTED);
        if (next != StoredZip.CENTRAL_SIGNATURE && next != StoredZip.END_SIGNATURE) throw refused(VoiceRefusal.GAP_BETWEEN_ENTRIES);
        int centralStart = position;
        for (ArchiveEntry entry : entries) position = centralEntry(position, entry);
        if (position + 4 > length) throw refused(VoiceRefusal.ARCHIVE_TRUNCATED);
        long after = signature(position);
        if (after == StoredZip.ZIP64_END_SIGNATURE || after == StoredZip.ZIP64_LOCATOR_SIGNATURE) throw refused(VoiceRefusal.ZIP64_NOT_SUPPORTED);
        if (after != StoredZip.END_SIGNATURE) throw refused(VoiceRefusal.CENTRAL_DIRECTORY_MISMATCH);
        end(position, entries.size(), centralStart);
        return entries;
    }

    private ArchiveEntry localEntry(int position, int index, Set<String> names) throws VoiceFormatException {
        require(position, StoredZip.LOCAL_HEADER_BYTES);
        int versionNeeded = u16(position + 4);
        int flags = u16(position + 6);
        int method = u16(position + 8);
        long crc = u32(position + 14);
        long compressed = u32(position + 18);
        long uncompressed = u32(position + 22);
        int nameLength = u16(position + 26);
        int extraLength = u16(position + 28);
        if (versionNeeded >= StoredZip.ZIP64_VERSION || compressed == StoredZip.ZIP64_MARKER || uncompressed == StoredZip.ZIP64_MARKER) {
            throw refused(VoiceRefusal.ZIP64_NOT_SUPPORTED);
        }
        if ((flags & StoredZip.DATA_DESCRIPTOR_FLAG) != 0) throw refused(VoiceRefusal.DATA_DESCRIPTOR_PRESENT);
        if (flags != StoredZip.FLAGS) throw refused(VoiceRefusal.UNSUPPORTED_ENTRY_FLAGS);
        if (method != StoredZip.METHOD_STORED || compressed != uncompressed) throw refused(VoiceRefusal.COMPRESSED_ENTRY);
        if (extraLength != 0) throw refused(VoiceRefusal.EXTRA_FIELD_PRESENT);
        require(position + StoredZip.LOCAL_HEADER_BYTES, nameLength);
        String name = name(position + StoredZip.LOCAL_HEADER_BYTES, nameLength);
        checkName(name, index, names);
        int dataOffset = position + StoredZip.LOCAL_HEADER_BYTES + nameLength;
        if (compressed > length - dataOffset) throw refused(VoiceRefusal.ARCHIVE_TRUNCATED);
        int size = (int) compressed;
        CRC32 checksum = new CRC32();
        checksum.update(data, dataOffset, size);
        if (checksum.getValue() != crc) throw refused(VoiceRefusal.ENTRY_CHECKSUM_MISMATCH);
        return new ArchiveEntry(name, position, dataOffset, size, crc);
    }

    private static void checkName(String name, int index, Set<String> names) throws VoiceFormatException {
        if (!VoiceClipFormat.inScheme(name)) throw refused(VoiceRefusal.ENTRY_NAME_OUTSIDE_SCHEME);
        if (!names.add(name)) throw refused(VoiceRefusal.DUPLICATE_ENTRY);
        if (index == 0) {
            if (!VoiceClipFormat.MANIFEST_ENTRY.equals(name)) throw refused(VoiceRefusal.MANIFEST_NOT_FIRST);
            return;
        }
        if (VoiceClipFormat.trackIndexOf(name) != index - 1) throw refused(VoiceRefusal.MISSING_TRACK);
    }

    private int centralEntry(int position, ArchiveEntry entry) throws VoiceFormatException {
        require(position, StoredZip.CENTRAL_HEADER_BYTES);
        if (signature(position) != StoredZip.CENTRAL_SIGNATURE) throw refused(VoiceRefusal.CENTRAL_DIRECTORY_MISMATCH);
        int local = entry.headerOffset();
        int nameLength = u16(position + 28);
        int extraLength = u16(position + 30);
        int commentLength = u16(position + 32);
        if (u16(position + 6) >= StoredZip.ZIP64_VERSION || u32(position + 42) == StoredZip.ZIP64_MARKER) throw refused(VoiceRefusal.ZIP64_NOT_SUPPORTED);
        if (extraLength != 0) throw refused(VoiceRefusal.EXTRA_FIELD_PRESENT);
        if (commentLength != 0) throw refused(VoiceRefusal.ZIP_COMMENT_PRESENT);
        boolean matches = u16(position + 6) == u16(local + 4)
                && u16(position + 8) == u16(local + 6)
                && u16(position + 10) == u16(local + 8)
                && u16(position + 12) == u16(local + 10)
                && u16(position + 14) == u16(local + 12)
                && u32(position + 16) == entry.crc()
                && u32(position + 20) == entry.size()
                && u32(position + 24) == entry.size()
                && nameLength == u16(local + 26)
                && u16(position + 34) == 0
                && u16(position + 36) == 0
                && u32(position + 38) == 0
                && u32(position + 42) == local;
        if (!matches) throw refused(VoiceRefusal.CENTRAL_DIRECTORY_MISMATCH);
        require(position + StoredZip.CENTRAL_HEADER_BYTES, nameLength);
        if (!name(position + StoredZip.CENTRAL_HEADER_BYTES, nameLength).equals(entry.name())) throw refused(VoiceRefusal.CENTRAL_DIRECTORY_MISMATCH);
        return position + StoredZip.CENTRAL_HEADER_BYTES + nameLength;
    }

    private void end(int position, int entries, int centralStart) throws VoiceFormatException {
        require(position, StoredZip.END_BYTES);
        int onDisk = u16(position + 8);
        int total = u16(position + 10);
        long centralSize = u32(position + 12);
        long centralOffset = u32(position + 16);
        if (onDisk == StoredZip.ZIP64_COUNT_MARKER || total == StoredZip.ZIP64_COUNT_MARKER || centralSize == StoredZip.ZIP64_MARKER
                || centralOffset == StoredZip.ZIP64_MARKER) {
            throw refused(VoiceRefusal.ZIP64_NOT_SUPPORTED);
        }
        if (u16(position + 20) != 0) throw refused(VoiceRefusal.ZIP_COMMENT_PRESENT);
        boolean matches = u16(position + 4) == 0 && u16(position + 6) == 0 && onDisk == entries && total == entries
                && centralSize == position - centralStart && centralOffset == centralStart;
        if (!matches) throw refused(VoiceRefusal.CENTRAL_DIRECTORY_MISMATCH);
        if (position + StoredZip.END_BYTES != length) throw refused(VoiceRefusal.TRAILING_BYTES);
    }

    private String name(int position, int nameLength) throws VoiceFormatException {
        for (int i = position; i < position + nameLength; i++) {
            if (data[i] < 0x20 || data[i] > 0x7E) throw refused(VoiceRefusal.ENTRY_NAME_OUTSIDE_SCHEME);
        }
        return new String(data, position, nameLength, StandardCharsets.US_ASCII);
    }

    private void require(int position, int bytes) throws VoiceFormatException {
        if (bytes > length - position) throw refused(VoiceRefusal.ARCHIVE_TRUNCATED);
    }

    private long signature(int position) {
        return u32(position);
    }

    private int u16(int position) {
        return LittleEndian.u16(data, position);
    }

    private long u32(int position) {
        return LittleEndian.u32(data, position);
    }

    private static VoiceFormatException refused(VoiceRefusal refusal) {
        return new VoiceFormatException(refusal);
    }
}
