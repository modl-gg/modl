package gg.modl.chat.text;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class UnicodeTables {
    static final String RESOURCE = "unicode-tables.bin";
    static final int CODE_POINTS = 0x110000;
    static final int IDENTITY = -1;
    static final int CLASS_SEPARATOR = 0;
    static final int CLASS_LETTER = 1;
    static final int CLASS_UPPER_LETTER = 2;
    static final int CLASS_DIGIT = 3;
    static final int CLASS_MARK = 4;
    static final int EVERY_SCRIPT = 0;

    private static final byte[] MAGIC = "MODLUCT3".getBytes(StandardCharsets.US_ASCII);
    private static final int LENGTH_SHIFT = 21;
    private static final int PAYLOAD_MASK = (1 << LENGTH_SHIFT) - 1;
    private static final int CLASS_BITS = 3;
    private static final int CLASS_MASK = (1 << CLASS_BITS) - 1;
    private static final int FLAG_MARK = 1 << CLASS_BITS;
    private static final int FLAG_OPTIONAL_MARKS = 1 << (CLASS_BITS + 1);
    private static final int SCRIPT_SHIFT = CLASS_BITS + 2;
    private static final int MAX_BLOCK_BITS = 16;

    static final UnicodeTables INSTANCE = load();

    private final String unicodeVersion;
    private final String sha256;
    private final long[][] scriptSets;
    private final int[] sequences;
    private final CodePointTable folds;
    private final CodePointTable skeletons;
    private final CodePointTable properties;

    private UnicodeTables(String unicodeVersion, String sha256, long[][] scriptSets, int[] sequences, CodePointTable folds,
            CodePointTable skeletons, CodePointTable properties) {
        this.unicodeVersion = unicodeVersion;
        this.sha256 = sha256;
        this.scriptSets = scriptSets;
        this.sequences = sequences;
        this.folds = folds;
        this.skeletons = skeletons;
        this.properties = properties;
    }

    private static UnicodeTables load() {
        byte[] bytes = BundledResource.bytes(UnicodeTables.class, RESOURCE);
        try {
            return read(new DataInputStream(new ByteArrayInputStream(bytes)), Sha256.hex(bytes));
        } catch (IOException e) {
            throw new IllegalStateException("The Unicode tables " + RESOURCE + " cannot be read", e);
        }
    }

    static UnicodeTables read(DataInputStream in, String sha256) throws IOException {
        byte[] magic = new byte[MAGIC.length];
        in.readFully(magic);
        if (!Arrays.equals(magic, MAGIC)) {
            throw new IOException("Not a modl Unicode table file");
        }
        String version = in.readUTF();
        int blockBits = in.readInt();
        if (blockBits < 1 || blockBits > MAX_BLOCK_BITS) {
            throw new IOException("Unsupported block size 2^" + blockBits);
        }
        int words = in.readInt();
        int setCount = in.readInt();
        if (words < 1 || setCount < 1) {
            throw new IOException("The script sets are empty");
        }
        long[][] scriptSets = new long[setCount][words];
        for (long[] set : scriptSets) {
            for (int i = 0; i < words; i++) {
                set[i] = in.readLong();
            }
        }
        int[] sequences = CodePointTable.readInts(in);
        CodePointTable folds = CodePointTable.read(in, blockBits);
        CodePointTable skeletons = CodePointTable.read(in, blockBits);
        CodePointTable properties = CodePointTable.read(in, blockBits);
        if (in.read() >= 0) {
            throw new IOException("The Unicode tables carry trailing bytes");
        }
        return new UnicodeTables(version, sha256, scriptSets, sequences, folds, skeletons, properties);
    }

    String unicodeVersion() {
        return unicodeVersion;
    }

    String sha256() {
        return sha256;
    }

    int foldEntry(int codePoint) {
        return folds.get(codePoint);
    }

    int skeletonEntry(int codePoint) {
        return skeletons.get(codePoint);
    }

    static int mappingLength(int entry) {
        return entry >>> LENGTH_SHIFT;
    }

    int mappingAt(int entry, int position) {
        int payload = entry & PAYLOAD_MASK;
        return mappingLength(entry) == 1 ? payload : sequences[payload + position];
    }

    int characterClass(int codePoint) {
        if (codePoint < 0 || codePoint >= CODE_POINTS) {
            return CLASS_SEPARATOR;
        }
        return properties.get(codePoint) & CLASS_MASK;
    }

    boolean isMark(int codePoint) {
        return hasFlag(codePoint, FLAG_MARK);
    }

    boolean takesOptionalMarks(int codePoint) {
        return hasFlag(codePoint, FLAG_OPTIONAL_MARKS);
    }

    int scriptSet(int codePoint) {
        return properties.get(codePoint) >>> SCRIPT_SHIFT;
    }

    boolean shareScript(int first, int second) {
        long[] firstSet = scriptSets[scriptSet(first)];
        long[] secondSet = scriptSets[scriptSet(second)];
        for (int word = 0; word < firstSet.length; word++) {
            if ((firstSet[word] & secondSet[word]) != 0) {
                return true;
            }
        }
        return false;
    }

    private boolean hasFlag(int codePoint, int flag) {
        return codePoint >= 0 && codePoint < CODE_POINTS && (properties.get(codePoint) & flag) != 0;
    }

    int scriptWords() {
        return scriptSets[EVERY_SCRIPT].length;
    }

    long scriptWord(int set, int word) {
        return scriptSets[set][word];
    }
}
