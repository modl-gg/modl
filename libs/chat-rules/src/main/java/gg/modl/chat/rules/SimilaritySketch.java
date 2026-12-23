package gg.modl.chat.rules;

import gg.modl.chat.text.NormalizedText;

import java.util.Arrays;

final class SimilaritySketch {
    static final int[] NONE = new int[0];
    static final int MIN_LENGTH = 8;
    static final int SIZE = 32;
    static final int SIMILAR_PERCENT = 80;

    private static final int SHINGLE = 3;
    private static final int MIX_FIRST = 0x85EBCA6B;
    private static final int MIX_SECOND = 0xC2B2AE35;
    private static final int MIX_SHIFT_FIRST = 16;
    private static final int MIX_SHIFT_SECOND = 13;
    private static final int COMBINE = 0x9E3779B1;
    private static final int PERCENT = 100;

    private SimilaritySketch() {
    }

    static int[] of(NormalizedText text) {
        int length = text.runs();
        if (length < MIN_LENGTH) {
            return NONE;
        }
        int[] hashes = new int[length - SHINGLE + 1];
        for (int i = 0; i < hashes.length; i++) {
            int hash = 0;
            for (int j = 0; j < SHINGLE; j++) {
                hash = (hash * COMBINE) ^ text.keyAt(i + j);
            }
            hashes[i] = mix(hash);
        }
        Arrays.sort(hashes);
        int[] smallest = new int[Math.min(SIZE, hashes.length)];
        int count = 0;
        for (int i = 0; i < hashes.length && count < smallest.length; i++) {
            if (i == 0 || hashes[i] != hashes[i - 1]) {
                smallest[count++] = hashes[i];
            }
        }
        return Arrays.copyOf(smallest, count);
    }

    static boolean similar(int[] first, int[] second) {
        if (first.length == 0 || second.length == 0) {
            return false;
        }
        int limit = Math.min(SIZE, first.length + second.length);
        int i = 0;
        int j = 0;
        int union = 0;
        int shared = 0;
        while (union < limit && (i < first.length || j < second.length)) {
            if (j >= second.length || (i < first.length && first[i] < second[j])) {
                i++;
            } else if (i >= first.length || second[j] < first[i]) {
                j++;
            } else {
                shared++;
                i++;
                j++;
            }
            union++;
        }
        return shared * PERCENT >= SIMILAR_PERCENT * union;
    }

    private static int mix(int value) {
        int hash = value;
        hash ^= hash >>> MIX_SHIFT_FIRST;
        hash *= MIX_FIRST;
        hash ^= hash >>> MIX_SHIFT_SECOND;
        hash *= MIX_SECOND;
        hash ^= hash >>> MIX_SHIFT_FIRST;
        return hash;
    }
}
