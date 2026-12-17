package gg.modl.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EmbeddedPayloadArchiveTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun aPayloadWhoseIndexMatchesItsJarsPasses() {
        assertEquals(emptyList<String>(), EmbeddedPayloadArchive.problems(payload(), VERSION))
    }

    @Test
    fun aPackedJarThatDoesNotMatchItsIndexIsRefused() {
        val problems = EmbeddedPayloadArchive.problems(payload(serverJar = "tampered".toByteArray()), VERSION)

        assertTrue(problems.any { "lib/$SERVER_JAR does not match its index.txt hash" in it }, problems.toString())
    }

    @Test
    fun aJarThatTheIndexDoesNotPackIsRefused() {
        val problems = EmbeddedPayloadArchive.problems(payload(extra = mapOf("lib/other.jar" to "x".toByteArray())), VERSION)

        assertTrue(problems.any { "lib/other.jar is not a packed library" in it }, problems.toString())
    }

    @Test
    fun aPayloadForAnotherVersionIsRefused() {
        val problems = EmbeddedPayloadArchive.problems(payload(), "3.0.1")

        assertTrue(problems.any { "version.txt is not 3.0.1" in it }, problems.toString())
    }

    private fun payload(serverJar: ByteArray = SERVER_BYTES, extra: Map<String, ByteArray> = emptyMap()): File {
        val index = ServerLibraryIndex(
            listOf(ServerLibraryIndex.PackedLibrary(SERVER_JAR, SERVER_BYTES.inputStream().use { it.sha256().toHex() }, SERVER_BYTES.size.toLong())),
            listOf(ServerLibraryIndex.CentralLibrary(MavenCoordinates("org.example", "library", "1.0"), "a".repeat(64), 10)),
        )
        val entries = mapOf(
            "${EmbeddedPayloadArchive.LIBRARY_DIRECTORY}/$SERVER_JAR" to serverJar,
            ServerLibraryIndex.FILE_NAME_IN_PAYLOAD to index.write().toByteArray(),
            EmbeddedPayloadArchive.VERSION_FILE to "$VERSION\n".toByteArray(),
        ) + extra
        val file = directory.resolve("modl-embedded-$VERSION.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return file
    }

    private companion object {
        const val VERSION = "3.0.0"
        const val SERVER_JAR = "modl-server-3.0.0-plain.jar"
        val SERVER_BYTES = "server".toByteArray()
    }
}
