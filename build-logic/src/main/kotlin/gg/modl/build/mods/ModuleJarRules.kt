package gg.modl.build.mods

import gg.modl.build.ArchiveEntries
import gg.modl.build.LegalNotices
import gg.modl.build.ModlPackages
import gg.modl.build.linkage.ClassFile

object ModuleJarRules {
    private val MODL_PATH = ModlPackages.ROOT.replace('.', '/') + "/"
    private const val META_INF = "${LegalNotices.META_INF}/"
    private const val CLASS_SUFFIX = ".class"
    private val JAVA_IDENTIFIER = Regex("[A-Za-z_$][A-Za-z0-9_$]*")

    fun packageProblems(jar: ArchiveEntries, loader: ModLoader): List<String> =
        jar.files.filter { '/' in it && !it.startsWith(META_INF) && !it.startsWith(MODL_PATH) }
            .map { it.substringBeforeLast('/') }.filter(::isPackageName).map { "$it/" }.toSortedSet()
            .map { "$it is outside $MODL_PATH; ${loader.displayName} loads the mod as a module, so every directory named like a package is one, and another mod may hold it too" }

    private fun isPackageName(directory: String): Boolean = directory.split('/').all(JAVA_IDENTIFIER::matches)

    fun classVersionProblems(jar: ArchiveEntries, loader: ModLoader, java: Int): List<String> =
        jar.classes().mapNotNull { (entry, bytes) ->
            val parsed = ClassFile.parseIfSupported(bytes) ?: return@mapNotNull "$entry is not a readable class"
            if (parsed.javaVersion <= java) null
            else "$entry needs Java ${parsed.javaVersion}, but ${loader.displayName} reads every class of the mod with Java $java"
        }

    fun referenceProblems(label: String, classes: Map<String, ByteArray>, forbidden: List<String>, reason: String): List<String> =
        classes.flatMap { (entry, bytes) ->
            val parsed = ClassFile.parseIfSupported(bytes) ?: return@flatMap emptyList()
            forbidden.filter { prefix -> parsed.referencedClasses.any { it.startsWith(prefix) } }.map { "$label: $entry references $it; $reason" }
        }

    fun classEntry(binaryName: String): String = binaryName.replace('.', '/') + CLASS_SUFFIX
}
