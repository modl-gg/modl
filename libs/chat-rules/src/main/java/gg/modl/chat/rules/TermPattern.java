package gg.modl.chat.rules;

import gg.modl.chat.text.NormalizedText;

import java.util.Arrays;

final class TermPattern {
    private static final char COUNT_SEPARATOR = '*';

    private final int[] keys;
    private final int[] counts;

    private TermPattern(int[] keys, int[] counts) {
        this.keys = keys;
        this.counts = counts;
    }

    static TermPattern of(NormalizedText normalized) {
        int[] keys = new int[normalized.runs()];
        int[] counts = new int[normalized.runs()];
        for (int run = 0; run < keys.length; run++) {
            keys[run] = normalized.keyAt(run);
            counts[run] = normalized.countAt(run);
        }
        return new TermPattern(keys, counts);
    }

    int[] keys() {
        return keys;
    }

    int length() {
        return keys.length;
    }

    boolean fits(NormalizedText text, int start) {
        for (int run = 0; run < counts.length; run++) {
            if (text.countAt(start + run) < counts[run]) {
                return false;
            }
        }
        return true;
    }

    String canonical() {
        StringBuilder text = new StringBuilder();
        for (int run = 0; run < keys.length; run++) {
            text.appendCodePoint(keys[run]);
            if (counts[run] > 1) {
                text.append(COUNT_SEPARATOR).append(counts[run]);
            }
        }
        return text.toString();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof TermPattern)) {
            return false;
        }
        TermPattern pattern = (TermPattern) other;
        return Arrays.equals(keys, pattern.keys) && Arrays.equals(counts, pattern.counts);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(keys) + Arrays.hashCode(counts);
    }
}
