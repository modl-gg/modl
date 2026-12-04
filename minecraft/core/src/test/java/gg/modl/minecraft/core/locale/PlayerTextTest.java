package gg.modl.minecraft.core.locale;

import org.junit.jupiter.api.Test;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerTextTest {

    @Test
    void plainTextIsUnchanged() {
        assertEquals("hello there, 1 + 1 = 2 <3", PlayerText.plain("hello there, 1 + 1 = 2 <3"));
    }

    @Test
    void nullBecomesEmpty() {
        assertEquals("", PlayerText.plain(null));
    }

    @Test
    void formattingCodesCannotBeTyped() {
        assertEquals("＆cl＆lred", PlayerText.plain("&c§l&lred"));
    }

    @Test
    void controlAndLineCharactersAreRemoved() {
        assertEquals("ab", PlayerText.plain("a\n\r\t\u0000  b"));
    }

    @Test
    void bidiOverridesAreRemoved() {
        assertEquals("abc", PlayerText.plain("a\u202ebc\u2066\u2069"));
    }

    @Test
    void anEscapedNewlineCannotBecomeALineBreak() {
        assertEquals("one＼ntwo", PlayerText.plain("one\\ntwo"));
    }

    @Test
    void substitutionIsSinglePassAndLeavesUnknownPlaceholders() {
        assertEquals("{b} ＆c {other}",
                PlayerText.substitute("{a} {b} {other}", mapOf("a", "{b}", "b", "&c")));
    }
}
