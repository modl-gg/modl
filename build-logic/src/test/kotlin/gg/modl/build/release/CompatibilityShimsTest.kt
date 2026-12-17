package gg.modl.build.release

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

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

    private fun problems(list: String, files: Map<String, String>): List<String> =
        CompatibilityShims.parse(list, LIST).problems(MARKER, files.keys) { path -> files[path]?.toByteArray() }

    private companion object {
        const val LIST = "releases/beta7-compat.txt"
        val MARKER = Regex("(?<![A-Za-z0-9])beta7(?![a-z0-9])|(?<![A-Z])Beta7(?![a-z0-9])")
    }
}
