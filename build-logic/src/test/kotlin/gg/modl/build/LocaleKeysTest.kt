package gg.modl.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.yaml.snakeyaml.constructor.DuplicateKeyException

class LocaleKeysTest {
    @Test
    fun nestedValuesAreLeafKeysByPath() {
        val keys = LocaleKeys.leafKeysOf("prefix: modl\nmenu:\n  title: Menu\n  buttons:\n    close: Close\n")

        assertEquals(setOf("prefix", "menu.title", "menu.buttons.close"), keys)
    }

    @Test
    fun listEntriesAreLeafKeysByIndex() {
        val keys = LocaleKeys.leafKeysOf("help:\n  lines:\n    - first\n    - second\n")

        assertEquals(setOf("help.lines[0]", "help.lines[1]"), keys)
    }

    @Test
    fun anEmptyFileHasNoKeys() {
        assertTrue(LocaleKeys.leafKeysOf("").isEmpty())
    }

    @Test
    fun aDuplicateKeyIsRefused() {
        val duplicate = assertThrows<DuplicateKeyException> { LocaleKeys.leafKeysOf("a:\n  b: x\n  b: y\n") }

        assertEquals("found duplicate key b", duplicate.problem)
        assertEquals(2, duplicate.problemMark.line)
    }

    @Test
    fun aDuplicateTopLevelKeyIsRefused() {
        assertThrows<DuplicateKeyException> { LocaleKeys.leafKeysOf("prefix: one\nprefix: two\n") }
    }
}
