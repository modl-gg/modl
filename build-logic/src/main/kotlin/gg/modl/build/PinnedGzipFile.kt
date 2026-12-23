package gg.modl.build

import org.gradle.api.GradleException
import java.io.File
import java.util.zip.GZIPInputStream

object PinnedGzipFile {
    const val SUFFIX = ".gz"

    fun read(stored: File, expectedSha256: String): String {
        if (!stored.isFile) {
            throw GradleException("Missing the pinned file $stored")
        }
        val content = GZIPInputStream(stored.inputStream()).use { it.readBytes() }
        val actual = content.inputStream().sha256().toHex()
        if (actual != expectedSha256) {
            throw GradleException("${stored.name.removeSuffix(SUFFIX)} in ${stored.name} has SHA-256 $actual, not the pinned $expectedSha256")
        }
        return content.toString(Charsets.UTF_8)
    }
}
