package gg.modl.chat.text;

final class HangulSyllables {
    static final int NONE = -1;

    private static final int FIRST_SYLLABLE = 0xAC00;
    private static final int FIRST_LEADING = 0x1100;
    private static final int FIRST_VOWEL = 0x1161;
    private static final int NO_TRAILING = 0x11A7;
    private static final int LEADING_COUNT = 19;
    private static final int VOWEL_COUNT = 21;
    private static final int TRAILING_COUNT = 28;
    private static final int SYLLABLE_COUNT = LEADING_COUNT * VOWEL_COUNT * TRAILING_COUNT;

    private HangulSyllables() {
    }

    static int composed(int previous, int next) {
        int leading = previous - FIRST_LEADING;
        int vowel = next - FIRST_VOWEL;
        if (isIndex(leading, LEADING_COUNT) && isIndex(vowel, VOWEL_COUNT)) {
            return FIRST_SYLLABLE + (leading * VOWEL_COUNT + vowel) * TRAILING_COUNT;
        }
        int syllable = previous - FIRST_SYLLABLE;
        int trailing = next - NO_TRAILING;
        boolean open = isIndex(syllable, SYLLABLE_COUNT) && syllable % TRAILING_COUNT == 0;
        return open && trailing > 0 && trailing < TRAILING_COUNT ? previous + trailing : NONE;
    }

    private static boolean isIndex(int value, int count) {
        return value >= 0 && value < count;
    }
}
