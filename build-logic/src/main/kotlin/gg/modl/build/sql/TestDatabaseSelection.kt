package gg.modl.build.sql

import org.gradle.api.GradleException

data class TestDatabaseSelection(val sqlite: Boolean, val external: List<TestDatabase>, val complete: Boolean) {
    companion object {
        const val NAMES_VARIABLE = "MODL_TEST_DIALECTS"
        const val ALL_VARIABLE = "MODL_REQUIRE_ALL_DIALECTS"
        const val SQLITE = "sqlite"

        fun of(databases: List<TestDatabase>, names: String?, all: Boolean): TestDatabaseSelection {
            val requested = names.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val known = listOf(SQLITE) + databases.map { it.name }
            val unknown = requested - known.toSet()
            if (unknown.isNotEmpty()) {
                throw GradleException("$NAMES_VARIABLE names unknown databases ${unknown.sorted()}, expected any of $known")
            }
            val selected = if (all) known.toSet() else requested.ifEmpty { setOf(SQLITE) }
            return TestDatabaseSelection(
                sqlite = SQLITE in selected,
                external = databases.filter { it.name in selected },
                complete = selected.containsAll(known),
            )
        }
    }
}
