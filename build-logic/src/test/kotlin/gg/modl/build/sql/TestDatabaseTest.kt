package gg.modl.build.sql

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class TestDatabaseTest {
    private val mysql = TestDatabase("mysql-8.4", "Mysql", "mysql:8.4")
    private val postgresql = TestDatabase("postgresql-15", "Postgresql", "postgres:15")
    private val databases = listOf(mysql, postgresql)

    @Test
    fun theListNamesTheDatabasesInOrder() {
        assertEquals(databases, TestDatabase.parseAll("mysql-8.4 Mysql mysql:8.4\npostgresql-15 Postgresql postgres:15\n"))
        assertEquals(TestDatabaseEngine.POSTGRESQL, postgresql.engine)
    }

    @Test
    fun aMalformedListIsRefused() {
        listOf(
            "mysql-8.4 mysql:8.4",
            "oracle-23 Oracle oracle:23",
            "mysql-8.4 Mysql mysql:8.4\nmysql-8.4 MysqlAgain mysql:8.4",
            "mysql-8.4 Mysql mysql:8.4\nmysql-9.0 Mysql mysql:9.0",
        ).forEach { assertThrows<GradleException> { TestDatabase.parseAll(it) } }
    }

    @Test
    fun sqliteIsSelectedWhenNothingElseIs() {
        listOf(null, "", " , ", "sqlite").forEach {
            assertEquals(TestDatabaseSelection(sqlite = true, external = emptyList(), complete = false), TestDatabaseSelection.of(databases, it, false))
        }
    }

    @Test
    fun namedDatabasesAreSelectedOnceAndInTheOrderOfTheList() {
        val selection = TestDatabaseSelection.of(databases, "postgresql-15, mysql-8.4,mysql-8.4", false)

        assertEquals(databases, selection.external)
        assertFalse(selection.sqlite || selection.complete)
    }

    @Test
    fun aRunIsCompleteWhenEveryDatabaseIsRequiredOrNamed() {
        val complete = TestDatabaseSelection(sqlite = true, external = databases, complete = true)

        assertEquals(complete, TestDatabaseSelection.of(databases, "mysql-8.4", true))
        assertEquals(complete, TestDatabaseSelection.of(databases, "postgresql-15,sqlite,mysql-8.4", false))
    }

    @Test
    fun anUnknownNameIsRefusedAndTheKnownOnesAreNamed() {
        listOf(false, true).forEach { all ->
            val failure = assertThrows<GradleException> { TestDatabaseSelection.of(databases, "mysql-8.4,mysql-9", all) }

            assertTrue(failure.message!!.contains("[mysql-9]"))
            assertTrue(failure.message!!.contains("[sqlite, mysql-8.4, postgresql-15]"))
        }
    }
}
