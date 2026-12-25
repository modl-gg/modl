package gg.modl.build.sql

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TestDatabaseOwnerTest {
    private val owner = TestDatabaseOwner("here", 42, 1_000)

    @Test
    fun anOwnerIsReadBackFromItsLabel() {
        assertEquals(owner, TestDatabaseOwner.parse(owner.label))
        listOf("", "42", "here/42", "here/many/1000").forEach { assertNull(TestDatabaseOwner.parse(it)) }
    }

    @Test
    fun anOwnerHasEndedWhenItsProcessIsGoneOrIsAnotherOne() {
        assertTrue(owner.hasEnded { null })
        assertTrue(owner.hasEnded { 2_000 })
        assertFalse(owner.hasEnded { 1_001 })
    }

    @Test
    fun aProcessWithoutAKnownStartCountsAsRunning() {
        assertFalse(owner.hasEnded { 0 })
        assertFalse(owner.copy(startedAt = 0).hasEnded { 2_000 })
    }

    @Test
    fun thisBuildIsRunning() {
        assertFalse(TestDatabaseOwner.ofThisBuild().hasEnded { TestDatabaseOwner.startOfProcess(it) })
    }
}
