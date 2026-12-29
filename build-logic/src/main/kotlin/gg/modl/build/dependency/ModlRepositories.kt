package gg.modl.build.dependency

import gg.modl.build.fabric.FabricRepositories
import net.neoforged.moddevgradle.boot.LegacyRepositoriesPlugin
import net.neoforged.moddevgradle.boot.RepositoriesPlugin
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
        repositories.releases("minecraftNatives", "https://libraries.minecraft.net/").mavenContent {
            includeGroup("org.lwjgl")
        }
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
        settings.plugins.apply(FabricRepositories::class.java)
        modLoaderRepositories(settings, repositories)
        repositories.exclusive(listOf(repositories.named("grim", "https://repo.grim.ac/snapshots")), groups = listOf("ac.grim.grimac"))
        repositories.exclusive(listOf(repositories.named("polar", "https://repo.polar.top/repository/polar/")), groups = listOf("top.polar"))
        repositories.exclusive(listOf(repositories.releases("maxhenkel", "https://maven.maxhenkel.de/repository/public/")),
            groups = listOf("de.maxhenkel.voicechat"))
        repositories.exclusive(listOf(repositories.releases("plasmoverse", "https://repo.plasmoverse.com/releases/")),
            groups = listOf("su.plo.slib"), groupTrees = listOf("su.plo.voice"))
        repositories.matching { it != mavenCentral }.configureEach {
            content {
                notForConfigurations(EMBEDDED_RUNTIME_CLASSPATH)
            }
        }
    }

    private fun modLoaderRepositories(settings: Settings, repositories: RepositoryHandler) {
        settings.plugins.apply(RepositoriesPlugin::class.java)
        settings.plugins.apply(LegacyRepositoriesPlugin::class.java)
        repositories.remove(repositories.getByName(MOD_DEV_MINECRAFT_LIBRARIES))
        repositories.exclusive(MOD_LOADER_REPOSITORIES.map(repositories::getByName), groupTrees = MOD_LOADER_GROUPS)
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
        private const val MOD_DEV_MINECRAFT_LIBRARIES = "Mojang Minecraft Libraries"
        private val MOD_LOADER_REPOSITORIES = listOf("NeoForged Releases", "Mojang Meta", "MinecraftForge")
        private val MOD_LOADER_GROUPS = listOf("net.neoforged", "net.minecraftforge", "cpw.mods", "de.oceanlabs.mcp", "org.spongepowered")
    }
}
