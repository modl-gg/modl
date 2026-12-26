package gg.modl.minecraft.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextCutTest {
    @Test
    void aTextWithinTheLimitIsKept() {
        String text = "lobby";

        assertSame(text, TextCut.cut(text, 5));
        assertSame(text, TextCut.cutWithEllipsis(text, 5));
    }

    @Test
    void aLongerTextIsCutToTheLimit() {
        assertEquals("lobb", TextCut.cut("lobby", 4));
        assertEquals("", TextCut.cut("lobby", 0));
    }

    @Test
    void aCutNeverSplitsASurrogatePair() {
        String text = "ab😀cd";

        assertEquals("ab", TextCut.cut(text, 3));
        assertEquals("ab😀", TextCut.cut(text, 4));
    }

    @Test
    void theEllipsisCountsTowardsTheLimit() {
        assertEquals("a long...", TextCut.cutWithEllipsis("a long text", 9));
    }

    @Test
    void aCutBeforeTheEllipsisNeverSplitsASurrogatePair() {
        assertEquals("ab...", TextCut.cutWithEllipsis("ab😀cdef", 6));
        assertEquals("ab😀...", TextCut.cutWithEllipsis("ab😀cdef", 7));
    }

    @Test
    void aNegativeLimitIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> TextCut.cut("text", -1));
    }
}
