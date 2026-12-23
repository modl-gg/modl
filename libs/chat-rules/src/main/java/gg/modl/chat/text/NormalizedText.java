package gg.modl.chat.text;

import java.util.Arrays;

public final class NormalizedText {
    public static final int WORD_SEPARATOR = ' ';

    private final String folded;
    private final String words;
    private final int[] keys;
    private final int[] counts;

    private NormalizedText(String folded, String words, int[] keys, int[] counts) {
        this.folded = folded;
        this.words = words;
        this.keys = keys;
        this.counts = counts;
    }

    static NormalizedText of(String folded, int[] words) {
        int[] keys = new int[words.length];
        int[] counts = new int[words.length];
        int runs = 0;
        for (int codePoint : words) {
            int key = MatchKeys.of(codePoint);
            if (runs > 0 && keys[runs - 1] == key && key != WORD_SEPARATOR) {
                counts[runs - 1]++;
            } else {
                keys[runs] = key;
                counts[runs] = 1;
                runs++;
            }
        }
        return new NormalizedText(folded, new String(words, 0, words.length), Arrays.copyOf(keys, runs), Arrays.copyOf(counts, runs));
    }

    public String folded() {
        return folded;
    }

    public String words() {
        return words;
    }

    public boolean isEmpty() {
        return keys.length == 0;
    }

    public int runs() {
        return keys.length;
    }

    public int keyAt(int run) {
        return keys[run];
    }

    public int countAt(int run) {
        return counts[run];
    }

    public boolean startsWord(int run) {
        return run == 0 || keys[run - 1] == WORD_SEPARATOR;
    }

    public boolean endsWord(int run) {
        return run == keys.length || keys[run] == WORD_SEPARATOR;
    }

    @Override
    public String toString() {
        return words;
    }
}
