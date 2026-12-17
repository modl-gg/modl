package gg.modl.build

import org.gradle.api.Plugin
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.initialization.Settings

class ModlRepositories : Plugin<Settings> {
    override fun apply(settings: Settings) {
        val management = settings.dependencyResolutionManagement
        management.repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
        val repositories = management.repositories
        val mavenCentral = repositories.mavenCentral()
        val spigotmc = repositories.named("spigotmc", "https://hub.spigotmc.org/nexus/content/groups/public/")
        val papermc = repositories.named("papermc", "https://repo.papermc.io/repository/maven-public/")
        repositories.exclusive(listOf(spigotmc), groups = listOf("org.spigotmc", "org.bukkit"))
        repositories.exclusive(listOf(papermc), groups = listOf("com.velocitypowered"), groupTrees = listOf("io.papermc"))
        repositories.exclusive(listOf(spigotmc, papermc), groups = listOf("net.md-5"))
        repositories.exclusive(listOf(repositories.releases("codemc", "https://repo.codemc.io/repository/maven-releases/")),
            groups = listOf("com.github.retrooper"))
        val minecraft = repositories.releases("minecraft", "https://libraries.minecraft.net/")
        repositories.exclusiveContent {
            forRepositories(minecraft)
            filter {
                includeGroup("com.mojang")
                includeVersionByRegex(".*", ".*", ".*-mojang")
            }
        }
        repositories.exclusive(listOf(repositories.named("fabric", "https://maven.fabricmc.net/")), groupTrees = listOf("net.fabricmc"))
        repositories.exclusive(listOf(repositories.named("grim", "https://repo.grim.ac/snapshots")), groups = listOf("ac.grim.grimac"))
        repositories.exclusive(listOf(repositories.named("polar", "https://repo.polar.top/repository/polar/")), groups = listOf("top.polar"))
        repositories.matching { it != mavenCentral }.configureEach {
            content {
                notForConfigurations(EMBEDDED_RUNTIME_CLASSPATH)
            }
        }
    }

    private fun RepositoryHandler.named(repositoryName: String, address: String): MavenArtifactRepository = maven {
        name = repositoryName
        setUrl(address)
    }

    private fun RepositoryHandler.releases(repositoryName: String, address: String): MavenArtifactRepository =
        named(repositoryName, address).apply {
            mavenContent {
                releasesOnly()
            }
        }

    private fun RepositoryHandler.exclusive(
        sources: List<ArtifactRepository>,
        groups: List<String> = emptyList(),
        groupTrees: List<String> = emptyList(),
    ) {
        exclusiveContent {
            forRepositories(*sources.toTypedArray())
            filter {
                groups.forEach { includeGroup(it) }
                groupTrees.forEach { includeGroupAndSubgroups(it) }
            }
        }
    }

    companion object {
        const val EMBEDDED_RUNTIME_CLASSPATH = "embeddedRuntimeClasspath"
    }
}
