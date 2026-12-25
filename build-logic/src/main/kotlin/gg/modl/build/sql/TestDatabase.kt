package gg.modl.build.sql

import org.gradle.api.GradleException
import java.io.Serializable

data class TestDatabase(val name: String, val taskSuffix: String, val image: String) : Serializable {
    val engine: TestDatabaseEngine get() = TestDatabaseEngine.ofDatabase(name)

    companion object {
        private const val COLUMNS = 3

        fun parseAll(text: String): List<TestDatabase> {
            val databases = text.lineSequence().filter { it.isNotBlank() }.map { parse(it) }.toList()
            databases.forEach { it.engine }
            listOf(databases.map { it.name }, databases.map { it.taskSuffix }).forEach { values ->
                if (values.toSet().size != values.size) throw GradleException("the test databases repeat a name or a task suffix: $values")
            }
            return databases
        }

        private fun parse(line: String): TestDatabase {
            val columns = line.split(' ')
            if (columns.size != COLUMNS) throw GradleException("a test database must be '<name> <task suffix> <image>', not '$line'")
            return TestDatabase(columns[0], columns[1], columns[2])
        }
    }
}
