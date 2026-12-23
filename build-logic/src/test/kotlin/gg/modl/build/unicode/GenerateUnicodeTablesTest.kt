package gg.modl.build.unicode

import gg.modl.build.sha256
import gg.modl.build.toHex
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.GZIPOutputStream

class GenerateUnicodeTablesTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun renderingTheSameDataTwiceGivesTheSameBytes() {
        assertArrayEquals(GenerateUnicodeTables.render(VERSION, FILES), GenerateUnicodeTables.render(VERSION, FILES))
    }

    @Test
    fun theOrderOfRecordsInTheSourcesDoesNotChangeTheTables() {
        val shuffled = FILES.mapValues { (source, text) ->
            if (source == UnicodeSource.UNICODE_DATA) text else text.lines().reversed().joinToString("\n")
        }

        assertArrayEquals(GenerateUnicodeTables.render(VERSION, FILES), GenerateUnicodeTables.render(VERSION, shuffled))
    }

    @Test
    fun theVersionIsPartOfTheTables() {
        assertTrue(!GenerateUnicodeTables.render(VERSION, FILES).contentEquals(GenerateUnicodeTables.render("99.0.0", FILES)))
    }

    @Test
    fun foldsDecomposeCaseFoldAndStrip() {
        val tables = NormalizationTables.build(UnicodeCharacterDatabase.parse(FILES))

        assertArrayEquals(intArrayOf('a'.code), tables.folds['A'.code])
        assertArrayEquals(intArrayOf('e'.code), tables.folds[0x00C9])
        assertArrayEquals(intArrayOf('f'.code, 'i'.code), tables.folds[0xFB01])
        assertArrayEquals(intArrayOf(), tables.folds[0x200B])
        assertArrayEquals(intArrayOf(NormalizationTables.SPACE), tables.folds[0x00A0])
        assertArrayEquals(intArrayOf('i'.code), tables.folds[0x0131])
        assertNull(tables.folds['a'.code])
        assertNull(tables.folds[0x0430])
    }

    @Test
    fun marksAreDroppedOnlyAfterBasesWhoseScriptTreatsThemAsOptional() {
        val tables = NormalizationTables.build(UnicodeCharacterDatabase.parse(FILES))

        assertArrayEquals(intArrayOf('e'.code), tables.folds[0x00C9])
        assertNull(tables.folds[0x304C])
        assertNull(tables.folds[0x0301])
        assertNull(tables.folds[0x3099])
        assertEquals(NormalizationTables.FLAG_NONSPACING_MARK, tables.properties[0x0301] and NormalizationTables.FLAG_NONSPACING_MARK)
        assertEquals(NormalizationTables.FLAG_NONSPACING_MARK, tables.properties[0x3099] and NormalizationTables.FLAG_NONSPACING_MARK)
        assertEquals(NormalizationTables.FLAG_OPTIONAL_MARKS, tables.properties['a'.code] and NormalizationTables.FLAG_OPTIONAL_MARKS)
        assertEquals(NormalizationTables.FLAG_OPTIONAL_MARKS, tables.properties[' '.code] and NormalizationTables.FLAG_OPTIONAL_MARKS)
        assertEquals(0, tables.properties[0x304B] and NormalizationTables.FLAG_OPTIONAL_MARKS)
        assertEquals(0, tables.properties[0x093E] and NormalizationTables.FLAG_NONSPACING_MARK)
    }

    @Test
    fun aMarkKeepsOnlyTheScriptsItBelongsTo() {
        val tables = NormalizationTables.build(UnicodeCharacterDatabase.parse(FILES))

        assertTrue(scriptSet(tables, 0x3099).any { it != 0L })
        assertTrue(scriptSet(tables, 0x0334).all { it == 0L })
        assertTrue(scriptSet(tables, 0x3099).zip(scriptSet(tables, 0x304B)).any { (mark, base) -> mark and base != 0L })
        assertTrue(scriptSet(tables, 0x3099).zip(scriptSet(tables, 0x4E00)).all { (mark, base) -> mark and base == 0L })
    }

    @Test
    fun excludedPrecompositionsAlwaysDecompose() {
        val tables = NormalizationTables.build(UnicodeCharacterDatabase.parse(FILES))

        assertArrayEquals(intArrayOf(0x0915, 0x093C), tables.folds[0x0958])
        assertNull(tables.folds[0x0929])
    }

    @Test
    fun keptMarksComposeOnlyFromIncludedCanonicalPairs() {
        val tables = NormalizationTables.build(UnicodeCharacterDatabase.parse(FILES))

        assertEquals(
            listOf(Triple(0x0928, 0x093C, 0x0929), Triple(0x304B, 0x3099, 0x304C)),
            tables.compositions.map { Triple(it.base, it.mark, it.composite) },
        )
    }

    @Test
    fun skeletonsMapOnlyForeignLettersOntoAscii() {
        val tables = NormalizationTables.build(UnicodeCharacterDatabase.parse(FILES))

        assertArrayEquals(intArrayOf('a'.code), tables.skeletons[0x0430])
        assertNull(tables.skeletons['a'.code])
        assertNull(tables.skeletons[0x0436])
    }

    @Test
    fun propertiesCarryTheClassAndTheScriptSet() {
        val tables = NormalizationTables.build(UnicodeCharacterDatabase.parse(FILES))
        val mask = (1 shl NormalizationTables.CLASS_BITS) - 1

        assertEquals(NormalizationTables.CLASS_UPPER_LETTER, tables.properties['A'.code] and mask)
        assertEquals(NormalizationTables.CLASS_LETTER, tables.properties['a'.code] and mask)
        assertEquals(NormalizationTables.CLASS_DIGIT, tables.properties['1'.code] and mask)
        assertEquals(NormalizationTables.CLASS_SEPARATOR, tables.properties[' '.code] and mask)
        assertEquals(NormalizationTables.CLASS_MARK, tables.properties[0x0301] and mask)
        assertEquals(NormalizationTables.CLASS_MARK, tables.properties[0x093E] and mask)
        assertEquals(NormalizationTables.CLASS_SEPARATOR, tables.properties[0x034F] and mask)
        assertEquals(NormalizationTables.EVERY_SCRIPT, tables.properties['1'.code] shr NormalizationTables.SCRIPT_SHIFT)
        assertTrue(tables.properties['a'.code] shr NormalizationTables.SCRIPT_SHIFT != tables.properties[0x0430] shr NormalizationTables.SCRIPT_SHIFT)
    }

    @Test
    fun pinnedFilesAreReadAndChecked() {
        FILES.forEach { (source, text) -> store(source, text) }

        assertEquals(FILES, UnicodeSource.readPinned(directory, checksums()))
    }

    @Test
    fun aFileThatDoesNotMatchItsPinIsRefused() {
        FILES.forEach { (source, text) -> store(source, text) }
        store(UnicodeSource.SCRIPTS, FILES.getValue(UnicodeSource.SCRIPTS) + "\n0062 ; Cyrillic\n")

        val refused = assertThrows<GradleException> { UnicodeSource.readPinned(directory, checksums()) }

        assertTrue(refused.message!!.contains("Scripts.txt"), refused.message)
    }

    @Test
    fun aMissingFileOrPinIsRefused() {
        FILES.forEach { (source, text) -> store(source, text) }
        directory.resolve(UnicodeSource.CONFUSABLES.storedName).delete()

        assertThrows<GradleException> { UnicodeSource.readPinned(directory, checksums()) }
        assertThrows<GradleException> { UnicodeSource.readPinned(directory, checksums() - UnicodeSource.CASE_FOLDING) }
    }

    private fun scriptSet(tables: NormalizationTables, codePoint: Int): LongArray =
        tables.scriptSets[tables.properties[codePoint] ushr NormalizationTables.SCRIPT_SHIFT]

    private fun store(source: UnicodeSource, text: String) {
        GZIPOutputStream(directory.resolve(source.storedName).outputStream()).use { it.write(text.toByteArray()) }
    }

    private fun checksums(): Map<UnicodeSource, String> = FILES.mapValues { (_, text) -> text.toByteArray().inputStream().sha256().toHex() }

    private companion object {
        const val VERSION = "18.0.0"

        val FILES = mapOf(
            UnicodeSource.UNICODE_DATA to listOf(
                "0000;<control>;Cc;0;BN;;;;;N;NULL;;;;",
                "0020;SPACE;Zs;0;WS;;;;;N;;;;;",
                "0031;DIGIT ONE;Nd;0;EN;;1;1;1;N;;;;;",
                "0041;LATIN CAPITAL LETTER A;Lu;0;L;;;;;N;;;;0061;",
                "0045;LATIN CAPITAL LETTER E;Lu;0;L;;;;;N;;;;0065;",
                "0061;LATIN SMALL LETTER A;Ll;0;L;;;;;N;;;0041;;0041",
                "0065;LATIN SMALL LETTER E;Ll;0;L;;;;;N;;;0045;;0045",
                "0066;LATIN SMALL LETTER F;Ll;0;L;;;;;N;;;0046;;0046",
                "0069;LATIN SMALL LETTER I;Ll;0;L;;;;;N;;;0049;;0049",
                "00A0;NO-BREAK SPACE;Zs;0;CS;<noBreak> 0020;;;;N;NON-BREAKING SPACE;;;;",
                "00C9;LATIN CAPITAL LETTER E WITH ACUTE;Lu;0;L;0045 0301;;;;N;;;;00E9;",
                "0131;LATIN SMALL LETTER DOTLESS I;Ll;0;L;;;;;N;;;0049;;0049",
                "0301;COMBINING ACUTE ACCENT;Mn;230;NSM;;;;;N;;;;;",
                "0334;COMBINING TILDE OVERLAY;Mn;1;NSM;;;;;N;;;;;",
                "034F;COMBINING GRAPHEME JOINER;Mn;0;NSM;;;;;N;;;;;",
                "0430;CYRILLIC SMALL LETTER A;Ll;0;L;;;;;N;;;0410;;0410",
                "0436;CYRILLIC SMALL LETTER ZHE;Ll;0;L;;;;;N;;;0416;;0416",
                "0915;DEVANAGARI LETTER KA;Lo;0;L;;;;;N;;;;;",
                "0928;DEVANAGARI LETTER NA;Lo;0;L;;;;;N;;;;;",
                "0929;DEVANAGARI LETTER NNNA;Lo;0;L;0928 093C;;;;N;;;;;",
                "093C;DEVANAGARI SIGN NUKTA;Mn;7;NSM;;;;;N;;;;;",
                "093E;DEVANAGARI VOWEL SIGN AA;Mc;0;L;;;;;N;;;;;",
                "0958;DEVANAGARI LETTER QA;Lo;0;L;0915 093C;;;;N;;;;;",
                "200B;ZERO WIDTH SPACE;Cf;0;BN;;;;;N;;;;;",
                "304B;HIRAGANA LETTER KA;Lo;0;L;;;;;N;;;;;",
                "304C;HIRAGANA LETTER GA;Lo;0;L;304B 3099;;;;N;;;;;",
                "3099;COMBINING KATAKANA-HIRAGANA VOICED SOUND MARK;Mn;8;NSM;;;;;N;;;;;",
                "4E00;<CJK Ideograph, First>;Lo;0;L;;;;;N;;;;;",
                "4E05;<CJK Ideograph, Last>;Lo;0;L;;;;;N;;;;;",
                "FB01;LATIN SMALL LIGATURE FI;Ll;0;L;<compat> 0066 0069;;;;N;;;;;",
            ).joinToString("\n"),
            UnicodeSource.CASE_FOLDING to listOf(
                "0041; C; 0061; # LATIN CAPITAL LETTER A",
                "0045; C; 0065; # LATIN CAPITAL LETTER E",
                "00C9; C; 00E9; # LATIN CAPITAL LETTER E WITH ACUTE",
                "1E9E; S; 00DF; # LATIN CAPITAL LETTER SHARP S",
            ).joinToString("\n"),
            UnicodeSource.PROP_LIST to listOf(
                "0020          ; White_Space # Zs       SPACE",
                "00A0          ; White_Space # Zs       NO-BREAK SPACE",
            ).joinToString("\n"),
            UnicodeSource.DERIVED_CORE_PROPERTIES to listOf(
                "034F          ; Default_Ignorable_Code_Point # Mn       COMBINING GRAPHEME JOINER",
                "200B          ; Default_Ignorable_Code_Point # Cf       ZERO WIDTH SPACE",
            ).joinToString("\n"),
            UnicodeSource.SCRIPTS to listOf(
                "0000..0040    ; Common",
                "0041..005A    ; Latin",
                "0061..007A    ; Latin",
                "00C9          ; Latin",
                "0131          ; Latin",
                "0301          ; Inherited",
                "0334          ; Inherited",
                "034F          ; Inherited",
                "0430..0436    ; Cyrillic",
                "0915..0958    ; Devanagari",
                "304B..304C    ; Hiragana",
                "3099          ; Inherited",
                "4E00..4E05    ; Han",
                "FB01          ; Latin",
            ).joinToString("\n"),
            UnicodeSource.SCRIPT_EXTENSIONS to listOf(
                "0301          ; Cyrl Latn                      # Mn       COMBINING ACUTE ACCENT",
                "3099          ; Hira Kana                      # Mn       COMBINING KATAKANA-HIRAGANA VOICED SOUND MARK",
            ).joinToString("\n"),
            UnicodeSource.PROPERTY_VALUE_ALIASES to listOf(
                "sc ; Cyrl                             ; Cyrillic",
                "sc ; Hira                             ; Hiragana",
                "sc ; Kana                             ; Katakana",
                "sc ; Latn                             ; Latin",
                "sc ; Zinh                             ; Inherited                        ; Qaai",
            ).joinToString("\n"),
            UnicodeSource.COMPOSITION_EXCLUSIONS to "0958    #  DEVANAGARI LETTER QA",
            UnicodeSource.CONFUSABLES to listOf(
                "\uFEFF0430 ;\t0061 ;\tMA\t# ( a -> a )",
                "0131 ;\t0069 ;\tMA\t# ( i -> i )",
                "0031 ;\t006C ;\tMA\t# ( 1 -> l )",
            ).joinToString("\n"),
        )
    }
}
