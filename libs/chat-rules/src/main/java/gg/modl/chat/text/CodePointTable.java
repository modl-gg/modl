package gg.modl.chat.text;

import java.io.DataInputStream;
import java.io.IOException;

final class CodePointTable {
    private final int blockBits;
    private final int blockMask;
    private final int[] index;
    private final int[] data;

    private CodePointTable(int blockBits, int[] index, int[] data) {
        this.blockBits = blockBits;
        this.blockMask = (1 << blockBits) - 1;
        this.index = index;
        this.data = data;
    }

    static CodePointTable read(DataInputStream in, int blockBits) throws IOException {
        int[] index = readInts(in);
        int[] data = readInts(in);
        int blockSize = 1 << blockBits;
        if ((long) index.length << blockBits != UnicodeTables.CODE_POINTS) {
            throw new IOException("A code point table covers " + ((long) index.length << blockBits) + " code points, not " + UnicodeTables.CODE_POINTS);
        }
        for (int offset : index) {
            if (offset < 0 || offset > data.length - blockSize) {
                throw new IOException("A code point table block starts outside its data");
            }
        }
        return new CodePointTable(blockBits, index, data);
    }

    static int[] readInts(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0) {
            throw new IOException("A table length is negative");
        }
        int[] values = new int[length];
        for (int i = 0; i < length; i++) {
            values[i] = in.readInt();
        }
        return values;
    }

    int get(int codePoint) {
        return data[index[codePoint >>> blockBits] + (codePoint & blockMask)];
    }
}
