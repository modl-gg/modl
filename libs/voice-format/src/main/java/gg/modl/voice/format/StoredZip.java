package gg.modl.voice.format;

final class StoredZip {
    static final long LOCAL_SIGNATURE = 0x04034b50L;
    static final long CENTRAL_SIGNATURE = 0x02014b50L;
    static final long END_SIGNATURE = 0x06054b50L;
    static final long ZIP64_END_SIGNATURE = 0x06064b50L;
    static final long ZIP64_LOCATOR_SIGNATURE = 0x07064b50L;
    static final int LOCAL_HEADER_BYTES = 30;
    static final int CENTRAL_HEADER_BYTES = 46;
    static final int END_BYTES = 22;
    static final int VERSION_NEEDED = 10;
    static final int VERSION_MADE_BY = 20;
    static final int ZIP64_VERSION = 45;
    static final int FLAGS = 0;
    static final int DATA_DESCRIPTOR_FLAG = 0x0008;
    static final int METHOD_STORED = 0;
    static final int TIME = 0;
    static final int DATE = (1 << 5) | 1;
    static final long ZIP64_MARKER = 0xFFFFFFFFL;
    static final int ZIP64_COUNT_MARKER = 0xFFFF;

    private StoredZip() {
    }
}
