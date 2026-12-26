package gg.modl.chat.text;

import org.junit.jupiter.api.Test;

import java.text.Normalizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextNormalizerTest {
    private static final int LAST_CODE_POINT = 0x10FFFF;

    @Test
    void foldingIsIdempotentForEveryCodePoint() {
        for (int codePoint = 0; codePoint <= LAST_CODE_POINT; codePoint++) {
            if (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) {
                continue;
            }
            String folded = TextNormalizer.fold(new String(Character.toChars(codePoint)));
            String refolded = TextNormalizer.fold(folded);
            if (!folded.equals(refolded)) {
                assertEquals(folded, refolded, "U+" + Integer.toHexString(codePoint));
            }
        }
    }

    @Test
    void foldingIsIdempotentForWords() {
        for (String text : new String[] {"Th1s  1s A t3st", "s p a c e d out", "\u0440\u0430\u0443\u0440\u0430l", "f\u200b-u-c-k", "a.b.c.d"}) {
            String words = TextNormalizer.normalize(text).words();
            assertEquals(words, TextNormalizer.normalize(words).words(), text);
        }
    }

    @Test
    void outputIsBoundedWhateverTheInput() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            text.append('\ufdfa');
        }

        NormalizedText normalized = TextNormalizer.normalize(text.toString());

        assertTrue(normalized.folded().codePointCount(0, normalized.folded().length()) <= TextNormalizer.MAX_CODE_POINTS);
        assertTrue(normalized.runs() <= TextNormalizer.MAX_CODE_POINTS);
    }

    @Test
    void marksSurviveOnlyAfterABaseOfTheirOwnScript() {
        assertTrue(TextNormalizer.keepsMark(0x304B, 0x3099));
        assertTrue(TextNormalizer.keepsMark(0x0915, 0x093C));
        assertFalse(TextNormalizer.keepsMark('e', 0x0301));
        assertFalse(TextNormalizer.keepsMark(0x304B, 0x0334));
        assertFalse(TextNormalizer.keepsMark(0x6F22, 0x3099));
        assertFalse(TextNormalizer.keepsMark(0x0915, 0x0301));
        assertFalse(TextNormalizer.keepsMark(TextNormalizer.NO_BASE, 0x3099));
        assertFalse(TextNormalizer.keepsMark(0x304B, 'a'));
    }

    @Test
    void keptMarksComposeOntoTheirBase() {
        assertFalse(TextNormalizer.keepsMarkApart(0x304B, 0x3099));
        assertFalse(TextNormalizer.keepsMarkApart(0x0928, 0x093C));
        assertTrue(TextNormalizer.keepsMarkApart(0x0915, 0x093C));
        assertFalse(TextNormalizer.keepsMarkApart('e', 0x0301));
        assertEquals("\u304c", TextNormalizer.fold("\u304b\u3099"));
        assertEquals("\u30d1", TextNormalizer.fold("\uff8a\uff9f"));
    }

    @Test
    void everyDecomposedHangulSyllableFoldsToItsSyllable() {
        for (int syllable = 0xAC00; syllable <= 0xD7A3; syllable++) {
            String composed = new String(Character.toChars(syllable));
            String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);
            if (!composed.equals(TextNormalizer.fold(decomposed))) {
                assertEquals(composed, TextNormalizer.fold(decomposed), "U+" + Integer.toHexString(syllable));
            }
        }
    }

    @Test
    void aDroppedMarkBetweenJamoStaysIdempotent() {
        String folded = TextNormalizer.fold("\u1112\u0301\u1161\u0301\u11ab");

        assertEquals("\ud55c", folded);
        assertEquals(folded, TextNormalizer.fold(folded));
    }

    @Test
    void onlyNeighbouringJamoOfOneSyllableCompose() {
        assertTrue(TextNormalizer.composesJamo(0x1100, 0x1161));
        assertTrue(TextNormalizer.composesJamo(0xAC00, 0x11A8));
        assertFalse(TextNormalizer.composesJamo(0xAC01, 0x11A8));
        assertFalse(TextNormalizer.composesJamo(0x1100, 0x11A8));
        assertFalse(TextNormalizer.composesJamo(0xAC00, 0x11A7));
        assertFalse(TextNormalizer.composesJamo(0x1161, 0x1100));
        assertFalse(TextNormalizer.composesJamo(TextNormalizer.NO_BASE, 0x1161));
    }

    @Test
    void loneSurrogatesAreDropped() {
        assertEquals("ab", TextNormalizer.fold("a\ud800b\udc00"));
    }

    @Test
    void wordBoundariesFollowTheSeparators() {
        NormalizedText normalized = TextNormalizer.normalize("ab cd");

        assertTrue(normalized.startsWord(0));
        assertFalse(normalized.startsWord(1));
        assertTrue(normalized.endsWord(2));
        assertTrue(normalized.startsWord(3));
        assertTrue(normalized.endsWord(normalized.runs()));
    }

    @Test
    void repeatedLettersShareOneRun() {
        NormalizedText normalized = TextNormalizer.normalize("heeello");

        assertEquals("heeello", normalized.words());
        assertEquals(4, normalized.runs());
        assertEquals(3, normalized.countAt(1));
        assertEquals(2, normalized.countAt(2));
    }
}
