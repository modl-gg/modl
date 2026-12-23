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
    static final int NO_COMPOSITE = -1;

    private static final byte[] MAGIC = "MODLUCT4".getBytes(StandardCharsets.US_ASCII);
    private static final int LENGTH_SHIFT = 21;
    private static final int PAYLOAD_MASK = (1 << LENGTH_SHIFT) - 1;
    private static final int CLASS_BITS = 3;
    private static final int CLASS_MASK = (1 << CLASS_BITS) - 1;
    private static final int FLAG_NONSPACING_MARK = 1 << CLASS_BITS;
    private static final int FLAG_OPTIONAL_MARKS = 1 << (CLASS_BITS + 1);
    private static final int SCRIPT_SHIFT = CLASS_BITS + 2;
    private static final int MAX_BLOCK_BITS = 16;
    private static final int PAIR_SHIFT = 21;

    static final UnicodeTables INSTANCE = load();

    private final String unicodeVersion;
    private final String sha256;
    private final long[][] scriptSets;
    private final int[] sequences;
    private final CodePointTable folds;
    private final CodePointTable skeletons;
    private final CodePointTable properties;
    private final long[] compositionPairs;
    private final int[] composites;

    private UnicodeTables(String unicodeVersion, String sha256, long[][] scriptSets, int[] sequences, CodePointTable folds,
            CodePointTable skeletons, CodePointTable properties, long[] compositionPairs, int[] composites) {
        this.unicodeVersion = unicodeVersion;
        this.sha256 = sha256;
        this.scriptSets = scriptSets;
        this.sequences = sequences;
        this.folds = folds;
        this.skeletons = skeletons;
        this.properties = properties;
        this.compositionPairs = compositionPairs;
        this.composites = composites;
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
        int compositionCount = in.readInt();
        if (compositionCount < 0 || compositionCount > CODE_POINTS) {
            throw new IOException("Invalid composition count " + compositionCount);
        }
        long[] compositionPairs = new long[compositionCount];
        int[] composites = new int[compositionCount];
        for (int i = 0; i < compositionCount; i++) {
            compositionPairs[i] = pair(codePoint(in), codePoint(in));
            composites[i] = codePoint(in);
            if (i > 0 && compositionPairs[i] <= compositionPairs[i - 1]) {
                throw new IOException("The compositions are not sorted by their pair");
            }
        }
        if (in.read() >= 0) {
            throw new IOException("The Unicode tables carry trailing bytes");
        }
        return new UnicodeTables(version, sha256, scriptSets, sequences, folds, skeletons, properties, compositionPairs, composites);
    }

    private static int codePoint(DataInputStream in) throws IOException {
        int codePoint = in.readInt();
        if (codePoint < 0 || codePoint >= CODE_POINTS) {
            throw new IOException("Invalid code point " + codePoint);
        }
        return codePoint;
    }

    private static long pair(int base, int mark) {
        return ((long) base << PAIR_SHIFT) | mark;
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

    boolean isNonspacingMark(int codePoint) {
        return hasFlag(codePoint, FLAG_NONSPACING_MARK);
    }

    int composite(int base, int mark) {
        if (base < 0 || base >= CODE_POINTS || mark < 0 || mark >= CODE_POINTS) {
            return NO_COMPOSITE;
        }
        int found = Arrays.binarySearch(compositionPairs, pair(base, mark));
        return found < 0 ? NO_COMPOSITE : composites[found];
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
