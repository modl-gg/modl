package gg.modl.build.testing

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class TestForksTest {
    @Test
    fun halfOfTheProcessorsRunTestsAndAtLeastOne() {
        assertEquals(listOf(1, 1, 1, 2, 5), listOf(1, 2, 3, 4, 10).map { TestForks.defaultFor(it) })
    }

    @Test
    fun aNumberFromTheCommandLineIsTaken() {
        assertEquals(3, TestForks.parse(" 3 "))
    }

    @Test
    fun anythingButAPositiveNumberIsRefused() {
        listOf("", "0", "-1", "many", "2.5").forEach { assertThrows<GradleException> { TestForks.parse(it) } }
    }
}
