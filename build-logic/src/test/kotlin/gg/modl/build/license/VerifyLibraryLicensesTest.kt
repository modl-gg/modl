package gg.modl.build.license

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import gg.modl.build.dependency.MavenCoordinates
import gg.modl.build.jar.TestJars
import gg.modl.build.version.library

class VerifyLibraryLicensesTest {
    @TempDir
    lateinit var directory: File

    private lateinit var texts: File

    @BeforeEach
    fun createTheLicenseTexts() {
        texts = directory.resolve("licenses").apply { mkdirs() }
        texts.resolve(TEXT).writeText("license")
    }

    @Test
    fun aLibraryWithItsOwnLicenseFilePasses() {
        listOf("META-INF/LICENSE", "META-INF/license.txt", "LICENCE.md", "COPYING", "META-INF/maven/example/LICENSE.zentus").forEach { entry ->
            assertEquals(emptyList<String>(), problems(listOf(library(entry)), emptyMap()), entry)
        }
    }

    @Test
    fun aMappedLibraryPasses() {
        assertEquals(emptyList<String>(), problems(listOf(library()), mapOf(MODULE to TEXT)))
        assertEquals(emptyList<String>(), problems(listOf(library()), mapOf(MODULE to null)))
    }

    @Test
    fun aLibraryWithNeitherIsNamed() {
        val expected = listOf("$COORDINATES has no license file in its jar and no text in licenses/")

        assertEquals(expected, problems(listOf(library()), emptyMap()))
        assertEquals(expected, problems(listOf(library("com/example/LICENSE.class", "com/example/LicenseManager.properties")), emptyMap()))
    }

    @Test
    fun aJarWithoutContentNeedsNoLicense() {
        val empty = jar(mapOf("META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\n".toByteArray()))

        assertEquals(emptyList<String>(), problems(listOf(COORDINATES to empty), emptyMap()))
    }

    @Test
    fun aMappingToAMissingTextIsRefused() {
        assertEquals(listOf("licenses/gone.txt is missing"), problems(listOf(library()), mapOf(MODULE to "gone.txt")))
    }

    @Test
    fun aMappingOfALibraryTheServerDoesNotUseIsRefused() {
        assertEquals(listOf("com.example:removed is mapped to a license text, but the server does not use it"),
            problems(listOf(library()), mapOf(MODULE to TEXT, "com.example:removed" to TEXT)))
    }

    @Test
    fun everyModuleHasOneLicense() {
        val modules = ServerLibraryLicense.entries.flatMap { it.modules }

        assertEquals(modules.distinct(), modules)
    }

    private fun problems(libraries: List<Pair<MavenCoordinates, File>>, textsByModule: Map<String, String?>): List<String> =
        VerifyLibraryLicenses.problems(libraries, textsByModule, texts)

    private fun library(vararg entries: String): Pair<MavenCoordinates, File> =
        COORDINATES to jar(entries.associateWith { "text".toByteArray() } + (TestJars.classEntry("com.example.Library") to TestJars.classFile("com.example.Library")))

    private fun jar(entries: Map<String, ByteArray>): File =
        File.createTempFile("library", ".jar", directory).apply { writeBytes(TestJars.zipped(entries)) }

    private companion object {
        const val MODULE = "com.example:library"
        const val TEXT = "example-MIT.txt"
        val COORDINATES = MavenCoordinates("com.example", "library", "1.0")
    }
}
