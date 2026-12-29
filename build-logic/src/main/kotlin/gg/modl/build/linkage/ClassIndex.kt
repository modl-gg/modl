package gg.modl.build.linkage

import gg.modl.build.jar.ClassPaths
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class ClassIndex private constructor(private val classes: Map<String, Lazy<ClassFile>>, private val archives: List<ZipFile>) : AutoCloseable {
    constructor(classFiles: Iterable<ClassFile>) : this(classFiles.reversed().associate { it.name to lazyOf(it) }, emptyList())

    operator fun get(name: String): ClassFile? = classes[name]?.value

    operator fun contains(name: String): Boolean = name in classes

    fun without(packages: PackageSet): ClassIndex = ClassIndex(classes.filterKeys { it !in packages }, emptyList())

    override fun close() = archives.forEach(ZipFile::close)

    companion object {
        private const val METADATA_DIRECTORY = "META-INF/"
        private const val MODULE_DESCRIPTOR = "module-info.class"

        fun open(jars: Iterable<File>): ClassIndex {
            val archives = openAll(jars)
            val classes = linkedMapOf<String, Lazy<ClassFile>>()
            archives.forEach { archive -> classesOf(archive).forEach { (name, classFile) -> classes.putIfAbsent(name, classFile) } }
            return ClassIndex(classes, archives)
        }

        private fun openAll(jars: Iterable<File>): List<ZipFile> {
            val opened = mutableListOf<ZipFile>()
            return runCatching { jars.mapTo(opened, ::ZipFile) }.onFailure { opened.forEach(ZipFile::close) }.getOrThrow()
        }

        private fun classesOf(archive: ZipFile): Sequence<Pair<String, Lazy<ClassFile>>> =
            archive.entries().asSequence().filter(::isClassOnTheClassPath).map { entry ->
                val name = entry.name.removeSuffix(ClassPaths.CLASS_SUFFIX)
                name to lazy(LazyThreadSafetyMode.NONE) { parse(archive, entry, name) }
            }

        private fun parse(archive: ZipFile, entry: ZipEntry, name: String): ClassFile {
            val parsed = archive.getInputStream(entry).use { ClassFile.parse(it.readBytes()) }
            check(parsed.name == name) { "${entry.name} in ${archive.name} holds the class ${parsed.name}" }
            return parsed
        }

        private fun isClassOnTheClassPath(entry: ZipEntry): Boolean =
            !entry.isDirectory &&
                entry.name.endsWith(ClassPaths.CLASS_SUFFIX) &&
                !entry.name.startsWith(METADATA_DIRECTORY) &&
                !entry.name.endsWith(MODULE_DESCRIPTOR)
    }
}
