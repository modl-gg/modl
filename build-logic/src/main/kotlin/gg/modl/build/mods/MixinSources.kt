package gg.modl.build.mods

import java.io.File

object MixinSources {
    private const val JAVA_EXTENSION = "java"

    fun classes(sourceRoots: Collection<File>, mixinPackage: String): List<String> {
        val packagePath = mixinPackage.replace('.', File.separatorChar)
        return sourceRoots.asSequence()
            .map { root -> root.resolve(packagePath) }
            .flatMap { base -> base.walkTopDown().filter { it.isFile && it.extension == JAVA_EXTENSION }.map { base to it } }
            .map { (base, file) -> file.relativeTo(base).path.removeSuffix(".$JAVA_EXTENSION").replace(File.separatorChar, '.') }
            .sorted()
            .toList()
    }
}
