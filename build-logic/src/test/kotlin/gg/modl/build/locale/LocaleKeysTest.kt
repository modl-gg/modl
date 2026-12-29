package gg.modl.build.locale

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.yaml.snakeyaml.constructor.DuplicateKeyException

class LocaleKeysTest {
    @Test
    fun nestedValuesAreLeavesByPath() {
        val leaves = LocaleKeys.leavesOf("prefix: modl\nmenu:\n  title: Menu\n  buttons:\n    close: Close\n")

        assertEquals(mapOf("prefix" to "modl", "menu.title" to "Menu", "menu.buttons.close" to "Close"), leaves)
    }

    @Test
    fun listEntriesAreLeavesByIndex() {
        val leaves = LocaleKeys.leavesOf("help:\n  lines:\n    - first\n    - second\n")

        assertEquals(mapOf("help.lines[0]" to "first", "help.lines[1]" to "second"), leaves)
    }

    @Test
    fun aKeyWithoutAValueIsAnEmptyText() {
        assertEquals(mapOf("title" to "", "count" to "3"), LocaleKeys.leavesOf("title:\ncount: 3\n"))
    }

    @Test
    fun anEmptyFileHasNoKeys() {
        assertTrue(LocaleKeys.leavesOf("").isEmpty())
    }

    @Test
    fun aDuplicateKeyIsRefused() {
        val duplicate = assertThrows<DuplicateKeyException> { LocaleKeys.leavesOf("a:\n  b: x\n  b: y\n") }

        assertEquals("found duplicate key b", duplicate.problem)
        assertEquals(2, duplicate.problemMark.line)
    }

    @Test
    fun aDuplicateTopLevelKeyIsRefused() {
        assertThrows<DuplicateKeyException> { LocaleKeys.leavesOf("prefix: one\nprefix: two\n") }
    }
}
