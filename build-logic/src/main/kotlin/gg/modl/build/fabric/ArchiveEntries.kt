package gg.modl.build.fabric

import groovy.json.JsonSlurper
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

class ArchiveEntries private constructor(val name: String, private val entries: Map<String, ByteArray>) {
    val names: Set<String>
        get() = entries.keys

    val files: Set<String>
        get() = entries.keys.filterNot { it.endsWith("/") }.toSet()

    fun has(entry: String): Boolean = entry in entries

    fun bytes(entry: String): ByteArray? = entries[entry]

    fun text(entry: String): String? = entries[entry]?.toString(Charsets.UTF_8)

    fun json(entry: String): Map<*, *>? = text(entry)?.let { content ->
        runCatching { JsonSlurper().parseText(content) as? Map<*, *> }.getOrNull()
    }

    fun classes(): Map<String, ByteArray> = entries.filterKeys { it.endsWith(CLASS_SUFFIX) }

    companion object {
        private const val CLASS_SUFFIX = ".class"

        fun read(file: File): ArchiveEntries = read(file.name, file.readBytes())

        fun read(name: String, bytes: ByteArray): ArchiveEntries {
            val entries = linkedMapOf<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry -> entries[entry.name] = zip.readBytes() }
            }
            return ArchiveEntries(name, entries)
        }
    }
}
