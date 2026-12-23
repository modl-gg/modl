package gg.modl.voice.format;

public final class ArchiveEntry {
    private final String name;
    private final int headerOffset;
    private final int dataOffset;
    private final int size;
    private final long crc;

    ArchiveEntry(String name, int headerOffset, int dataOffset, int size, long crc) {
        this.name = name;
        this.headerOffset = headerOffset;
        this.dataOffset = dataOffset;
        this.size = size;
        this.crc = crc;
    }

    public String name() {
        return name;
    }

    public int headerOffset() {
        return headerOffset;
    }

    public int dataOffset() {
        return dataOffset;
    }

    public int size() {
        return size;
    }

    public long crc() {
        return crc;
    }
}
