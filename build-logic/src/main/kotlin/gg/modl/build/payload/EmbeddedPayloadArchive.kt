package gg.modl.build.payload

import gg.modl.build.sha256
import gg.modl.build.toHex
import java.io.File
import java.util.zip.ZipFile

object EmbeddedPayloadArchive {
    const val LIBRARY_DIRECTORY = "lib"
    const val VERSION_FILE = "version.txt"
    const val RUNTIME_LAYOUT_CLASS = "gg.modl.minecraft.core.embedded.payload.EmbeddedPayloadLayout"

    val RUNTIME_LAYOUT_CONSTANTS = mapOf(
        "LIBRARY_DIRECTORY" to LIBRARY_DIRECTORY,
        "VERSION_FILE" to VERSION_FILE,
        "LIBRARY_INDEX" to ServerLibraryIndex.FILE_NAME_IN_PAYLOAD,
    )

    fun problems(archive: File, expectedVersion: String): List<String> = ZipFile(archive).use { payload ->
        val label = archive.name
        val entries = payload.entries().asSequence().map { it.name }.toSet()
        fun text(entry: String): String? = payload.getEntry(entry)?.let { payload.getInputStream(it).bufferedReader().readText() }

        val problems = mutableListOf<String>()
        val indexEntry = ServerLibraryIndex.FILE_NAME_IN_PAYLOAD
        val index = text(indexEntry)?.let { content ->
            runCatching { ServerLibraryIndex.parse(content) }.onFailure { problems += "$label $indexEntry: ${it.message}" }.getOrNull()
        }
        if (indexEntry !in entries) problems += "$label has no $indexEntry"
        if (index != null) {
            if (index.packed.isEmpty()) problems += "$label $indexEntry packs no server jar"
            if (index.central.isEmpty()) problems += "$label $indexEntry lists no libraries to download from Maven Central"
            index.packed.forEach { library ->
                val entry = "$LIBRARY_DIRECTORY/${library.fileName}"
                val zipEntry = payload.getEntry(entry)
                when {
                    zipEntry == null -> problems += "$label $indexEntry packs ${library.fileName} but $entry is missing"
                    payload.getInputStream(zipEntry).use { it.sha256().toHex() } != library.sha256 ->
                        problems += "$label $entry does not match its $indexEntry hash"
                    zipEntry.size != library.size -> problems += "$label $entry does not match its $indexEntry size"
                }
            }
            val packedNames = index.packed.map { "$LIBRARY_DIRECTORY/${it.fileName}" }.toSet()
            entries.filter { it.startsWith("$LIBRARY_DIRECTORY/") && !it.endsWith("/") && it !in packedNames }
                .forEach { problems += "$label $it is not a packed library in $indexEntry" }
        }
        if (text(VERSION_FILE)?.trim() != expectedVersion) problems += "$label $VERSION_FILE is not $expectedVersion"
        problems
    }
}
