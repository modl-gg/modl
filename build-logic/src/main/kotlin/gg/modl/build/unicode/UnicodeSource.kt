package gg.modl.build.unicode

import gg.modl.build.sha256
import gg.modl.build.toHex
import org.gradle.api.GradleException
import java.io.File
import java.io.Serializable
import java.util.zip.GZIPInputStream

enum class UnicodeSource(val fileName: String) : Serializable {
    UNICODE_DATA("UnicodeData.txt"),
    CASE_FOLDING("CaseFolding.txt"),
    PROP_LIST("PropList.txt"),
    DERIVED_CORE_PROPERTIES("DerivedCoreProperties.txt"),
    SCRIPTS("Scripts.txt"),
    CONFUSABLES("confusables.txt");

    val storedName: String
        get() = "$fileName$STORED_SUFFIX"

    companion object {
        const val STORED_SUFFIX = ".gz"

        fun readPinned(directory: File, checksums: Map<UnicodeSource, String>): Map<UnicodeSource, String> {
            val unpinned = entries.filter { it !in checksums }
            if (unpinned.isNotEmpty()) {
                throw GradleException("No SHA-256 is pinned for ${unpinned.joinToString { it.fileName }}")
            }
            return entries.associateWith { source -> source.readPinned(directory, checksums.getValue(source)) }
        }
    }

    private fun readPinned(directory: File, expectedSha256: String): String {
        val stored = directory.resolve(storedName)
        if (!stored.isFile) {
            throw GradleException("Missing the pinned Unicode file $stored")
        }
        val content = GZIPInputStream(stored.inputStream()).use { it.readBytes() }
        val actual = content.inputStream().sha256().toHex()
        if (actual != expectedSha256) {
            throw GradleException("$fileName in $storedName has SHA-256 $actual, not the pinned $expectedSha256")
        }
        return content.toString(Charsets.UTF_8)
    }
}
