package gg.modl.chat.text;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnicodeTablesTest {
    @Test
    void tablesCarryThePinnedUnicodeVersion() {
        assertEquals("18.0.0", CharacterClasses.unicodeVersion());
    }

    @Test
    void characterClassesComeFromTheTables() {
        assertTrue(CharacterClasses.isUpperCaseLetter('A'));
        assertTrue(CharacterClasses.isLetter('a'));
        assertFalse(CharacterClasses.isUpperCaseLetter('a'));
        assertTrue(CharacterClasses.isLetter(0x0436));
        assertTrue(CharacterClasses.isLetter(0x65E5));
        assertTrue(CharacterClasses.isDigit(0x0663));
        assertTrue(CharacterClasses.isAsciiDigit('7'));
        assertFalse(CharacterClasses.isAsciiDigit(0x0663));
        assertFalse(CharacterClasses.isWordCharacter(' '));
        assertFalse(CharacterClasses.isWordCharacter('!'));
        assertFalse(CharacterClasses.isWordCharacter(0x1F600));
        assertFalse(CharacterClasses.isWordCharacter(-1));
        assertFalse(CharacterClasses.isWordCharacter(0x110000));
    }

    @Test
    void aDamagedTableIsRefused() {
        byte[] damaged = "NOTTABLE".getBytes(StandardCharsets.US_ASCII);

        assertThrows(IOException.class, () -> UnicodeTables.read(new DataInputStream(new ByteArrayInputStream(damaged)), ""));
    }
}
