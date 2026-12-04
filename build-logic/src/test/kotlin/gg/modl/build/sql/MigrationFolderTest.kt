package gg.modl.build.sql

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MigrationFolderTest {
    @TempDir
    lateinit var root: File

    @Test
    fun hiddenFilesAreNotMigrations() {
        val sqlite = dialectFolder()
        File(sqlite, "V1__baseline.sql").writeText(BASELINE)
        File(sqlite, ".DS_Store").writeBytes(byteArrayOf(0, 0, 0, 1, 66, 117, 100, 49, -1, -2))

        val folder = MigrationFolder.read(sqlite)

        assertEquals("sqlite", folder.dialect)
        assertEquals(setOf("V1__baseline.sql"), folder.files.keys)
    }

    @Test
    fun otherFilesStayListedSoParityReportsThem() {
        val sqlite = dialectFolder()
        File(sqlite, "V1__baseline.sql").writeText(BASELINE)
        File(sqlite, "notes.txt").writeText("players\n")

        val folder = MigrationFolder.read(sqlite)

        assertEquals(setOf("V1__baseline.sql", "notes.txt"), folder.files.keys)
        assertEquals(
            listOf("sqlite/notes.txt: the name must match V<version>__<lower_snake_description>.sql"),
            MigrationParity.problems(listOf(folder)),
        )
    }

    private fun dialectFolder(): File = File(root, "sqlite").apply { mkdirs() }

    private companion object {
        const val BASELINE = "CREATE TABLE players (id VARCHAR(36) NOT NULL PRIMARY KEY);\n"
    }
}
