package gg.modl.voice.format;

final class OggCrc {
    private static final int POLYNOMIAL = 0x04C11DB7;
    private static final int[] TABLE = table();

    private OggCrc() {
    }

    static int update(int crc, byte[] data, int offset, int length) {
        int value = crc;
        for (int i = offset; i < offset + length; i++) {
            value = (value << 8) ^ TABLE[((value >>> 24) ^ (data[i] & 0xFF)) & 0xFF];
        }
        return value;
    }

    private static int[] table() {
        int[] table = new int[256];
        for (int i = 0; i < 256; i++) {
            int value = i << 24;
            for (int bit = 0; bit < 8; bit++) {
                value = (value & 0x80000000) != 0 ? (value << 1) ^ POLYNOMIAL : value << 1;
            }
            table[i] = value;
        }
        return table;
    }
}
