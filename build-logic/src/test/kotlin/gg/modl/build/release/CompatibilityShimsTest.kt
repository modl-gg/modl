package gg.modl.build.release

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class CompatibilityShimsTest {
    @Test
    fun anHonestListHasNoProblems() {
        val files = mapOf(
            LIST to "",
            "src/Beta7Fields.java" to "class Beta7Fields {}",
            "src/Writer.java" to "Beta7Fields.API; channel();",
            "src/Other.java" to "class Other {}",
        )

        assertEquals(emptyList<String>(), problems("src/Beta7Fields.java\nsrc/Writer.java channel();\n", files))
    }

    @Test
    fun aMissingFileOrTextIsReported() {
        val files = mapOf(LIST to "", "src/Writer.java" to "write();")

        assertEquals(
            listOf("$LIST names src/Gone.java, which is not in the repository", "src/Writer.java no longer contains 'channel();'"),
            problems("src/Gone.java\nsrc/Writer.java channel();\n", files),
        )
    }

    @Test
    fun aFileThatMentionsTheMarkerMustBeListed() {
        val files = mapOf(LIST to "", "src/Reader.java" to "assertBeta7Reads();", "beta7/fixture.json" to "{}")

        assertEquals(
            listOf("beta7/fixture.json mentions 'beta7' but $LIST does not list it", "src/Reader.java mentions 'Beta7' but $LIST does not list it"),
            problems("", files),
        )
    }

    @Test
    fun binaryContentAndLockfilesAreNotSearched() {
        val files = mapOf(LIST to "", "a.png" to "\u0000Beta7", "package-lock.json" to "sha512-xBeta7+", "proto/buf.lock" to "Beta7")

        assertEquals(emptyList<String>(), problems("", files))
    }

    @Test
    fun aRepeatedLineIsRefused() {
        val failure = assertThrows<GradleException> { CompatibilityShims.parse("a.java x\na.java x\n", LIST) }

        assertTrue(failure.message.orEmpty().contains("more than once"), failure.message)
    }

    @Test
    fun theMarkerFindsTheNameInEachCaseAsAWordOrIdentifierPart() {
        listOf("beta7", "beta7-compat.txt", "Beta7ReaderFields", "assertBeta7Reads", "BETA7_FIELDS", "beta7Reader").forEach {
            assertTrue(MARKER.containsMatchIn(it), it)
        }
        listOf("xbeta7", "beta70", "Beta7s", "XBeta7", "bETA7", "ABETA7").forEach {
            assertFalse(MARKER.containsMatchIn(it), it)
        }
    }

    @Test
    fun theSharedMarkerFixtureHoldsForTheMarkerAndTheLockfileRule() {
        val fixture = File(System.getProperty("modl.compatibilityShimMarkersFixture")).readLines()
            .filter(String::isNotBlank)
            .map { it.substringBefore(' ') to it.substringAfter(' ') }
        val name = fixture.single { it.first == "marker" }.second
        val marker = CompatibilityShims.markerOf(name)
        val list = "releases/$name-compat.txt"
        fixture.forEach { (kind, sample) ->
            when (kind) {
                "marker" -> Unit
                "match" -> assertTrue(marker.containsMatchIn(sample), sample)
                "miss" -> assertFalse(marker.containsMatchIn(sample), sample)
                "lockfile" -> assertEquals(emptyList<String>(), mentionProblems(marker, list, sample, name), sample)
                "searched" -> assertEquals(listOf("$sample mentions '$name' but $list does not list it"), mentionProblems(marker, list, sample, name), sample)
                else -> throw AssertionError("The marker fixture has the unknown kind '$kind'")
            }
        }
    }

    @Test
    fun aListIsAReleasesFileWithTheListSuffix() {
        assertEquals("beta7", CompatibilityShims.listNameOf("releases/beta7-compat.txt"))
        listOf("releases/README.md", "other/beta7-compat.txt", "releases/nested/beta7-compat.txt", "releases/beta7.txt").forEach {
            assertEquals(null, CompatibilityShims.listNameOf(it), it)
        }
        assertEquals(listOf("a.java", "b.java"), CompatibilityShims.listedPaths("a.java\n\nb.java some text\n"))
    }

    @Test
    fun theShimNameComesFromTheListFileName() {
        assertEquals("beta7", CompatibilityShims.nameOf("beta7-compat.txt"))
        listOf("beta7.txt", "BETA7-compat.txt", "-compat.txt", "beta 7-compat.txt").forEach {
            assertThrows<GradleException>(it) { CompatibilityShims.nameOf(it) }
        }
    }

    private fun mentionProblems(marker: Regex, list: String, path: String, name: String): List<String> {
        val files = mapOf(list to "", path to "uses $name")
        return CompatibilityShims.parse("", list).problems(marker, files.keys) { files[it]?.toByteArray() }
    }

    private fun problems(list: String, files: Map<String, String>): List<String> =
        CompatibilityShims.parse(list, LIST).problems(MARKER, files.keys) { path -> files[path]?.toByteArray() }

    private companion object {
        const val LIST = "releases/beta7-compat.txt"
        val MARKER = CompatibilityShims.markerOf(CompatibilityShims.nameOf("beta7-compat.txt"))
    }
}
