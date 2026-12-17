package gg.modl.build.mods

import org.gradle.api.Project
import org.gradle.api.file.Directory

class ModAdapterSources private constructor(
    private val roots: List<Directory>,
    private val modded: Directory,
    private val loaderRoots: List<String>,
    private val families: List<String>,
) {
    fun directories(kind: String): List<Directory> =
        roots.map { it.dir("$SHARED/$kind") } +
            loaderRoots.map { modded.dir("$it/$kind") } +
            families.flatMap { family -> roots.map { it.dir("$FAMILIES/$family/$kind") } }

    companion object {
        const val JAVA = "java"
        const val TEST = "test"
        const val RESOURCES = "resources"
        private const val SHARED = "shared"
        private const val FAMILIES = "families"

        fun of(project: Project, target: ModTarget): ModAdapterSources {
            val settings = project.layout.settingsDirectory
            val modded = settings.dir(ModdedLayout.DIRECTORY)
            return ModAdapterSources(
                listOf(modded, settings.dir(target.loader.directory)),
                modded,
                listOfNotNull(target.loader.mixinTargets.sourceRoot),
                target.families,
            )
        }
    }
}
