package gg.modl.build.dependency

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GenerateLibraryVersionsTest {
    @Test
    fun aPlainLibraryIsPinnedByItsCoordinatesFileAndChecksum() {
        val declaration = GenerateLibraryVersions.libraryDeclaration(
            "IMPORT_H2_LEGACY", MavenCoordinates("com.h2database", "h2", "1.4.200"), "h2-1.4.200.jar", "c2hh", 2_303_679L,
            false,
        )

        assertEquals(
            "    static final LibraryRecord IMPORT_H2_LEGACY = LibraryRecord.of(\"com{}h2database\", \"h2\", \"1.4.200\", " +
                "\"h2-1.4.200.jar\", \"c2hh\", 2303679L);",
            declaration,
        )
    }

    @Test
    fun aClassifiedLibraryNamesItsClassifierBeforeItsRelocations() {
        val declaration = GenerateLibraryVersions.libraryDeclaration(
            "IMPORT_HSQLDB", MavenCoordinates("org.hsqldb", "hsqldb", "2.7.4", "jdk8"), "hsqldb-2.7.4-jdk8.jar", "c2hh", 1_646_574L,
            true,
        )

        assertEquals(
            "    static final LibraryRecord IMPORT_HSQLDB = LibraryRecord.of(\"org{}hsqldb\", \"hsqldb\", \"2.7.4\", " +
                "\"hsqldb-2.7.4-jdk8.jar\", \"c2hh\", 1646574L).classifiedAs(\"jdk8\").relocatedBy(RELOCATIONS);",
            declaration,
        )
    }
}
