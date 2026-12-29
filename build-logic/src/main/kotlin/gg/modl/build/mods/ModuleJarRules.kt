package gg.modl.build.mods

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.ClassPaths
import gg.modl.build.jar.ModlPackages
import gg.modl.build.license.LegalNotices
import gg.modl.build.linkage.ClassFile

object ModuleJarRules {
    private val MODL_PATH = ClassPaths.packagePath(ModlPackages.ROOT)
    private const val META_INF = "${LegalNotices.META_INF}/"
    private const val NESTED_CLASS_MARK = '$'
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
            parsed.referencesInto(forbidden).map { "$label: $entry references $it; $reason" }
        }

    fun mixinProblems(label: String, jar: ArchiveEntries, mixinPackage: String, listed: List<String>): List<String> {
        val expected = listed.map { ClassPaths.classEntry("$mixinPackage.$it") }
        val mixinPath = ClassPaths.packagePath(mixinPackage)
        val empty = if (listed.isEmpty()) listOf("$label lists no mixins") else emptyList()
        val missing = expected.filterNot(jar::has).map { "$label lists $it, which is not in the jar" }
        val unlisted = jar.classes().keys.filter { it.startsWith(mixinPath) && NESTED_CLASS_MARK !in it.substringAfterLast('/') && it !in expected }
            .map { "$label does not list $it, so no server applies it" }
        return empty + missing + unlisted
    }
}
