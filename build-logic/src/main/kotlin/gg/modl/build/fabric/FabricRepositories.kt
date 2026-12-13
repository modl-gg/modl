package gg.modl.build.fabric

import net.fabricmc.loom.LoomRepositoryPlugin
import net.fabricmc.loom.extension.LoomFiles
import org.gradle.api.Plugin
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.initialization.Settings
import java.io.File

class FabricRepositories : Plugin<Settings> {
    override fun apply(settings: Settings) {
        val files = LoomFiles.create(settings)
        val repositories = settings.dependencyResolutionManagement.repositories
        exclusive(repositories, REMAPPED_MOD_GROUPS, local(repositories, "LoomLocalRemappedMods", files.remappedModCache))
        exclusive(repositories, MINECRAFT_GROUPS,
            local(repositories, "LoomGlobalMinecraft", files.globalMinecraftRepo),
            local(repositories, "LoomLocalMinecraft", files.localMinecraftRepo))
        settings.gradle.beforeProject {
            pluginManager.apply(LoomRepositoryPlugin.RepositoryManagementPlugin::class.java)
        }
    }

    private fun local(repositories: RepositoryHandler, repositoryName: String, directory: File): ArtifactRepository =
        repositories.maven {
            name = repositoryName
            url = directory.toURI()
        }

    private fun exclusive(repositories: RepositoryHandler, groups: List<String>, vararg local: ArtifactRepository) {
        repositories.exclusiveContent {
            forRepositories(*local)
            filter {
                groups.forEach { includeGroupAndSubgroups(it) }
            }
        }
    }

    private companion object {
        val MINECRAFT_GROUPS = listOf("net.minecraft", "loom")
        val REMAPPED_MOD_GROUPS = listOf("remapped")
    }
}
