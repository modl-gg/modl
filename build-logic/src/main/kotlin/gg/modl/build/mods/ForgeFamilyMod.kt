package gg.modl.build.mods

import gg.modl.build.ArchiveEntries
import gg.modl.build.ModuleHost
import gg.modl.build.forge.ForgeDistribution
import gg.modl.build.neoforge.NeoForgeDistribution
import org.gradle.api.artifacts.VersionCatalog
import java.io.Serializable

interface ForgeFamilyMod {
    val loader: ModLoader
    val host: ModuleHost
    val adapterArtifact: String
    val dialect: ModsTomlDialect
    val metadataPath: String
    val moduleName: String
    val loaderMod: String
    val minecraftMod: String

    fun loaderVersionRange(catalog: VersionCatalog): String

    fun loaderDependencyRange(lowestLoaderBuild: String): String

    fun mixinConfigs(adapters: List<ModAdapter>): List<String>

    fun manifestAttributes(): Map<String, String>

    fun nestedModules(catalog: VersionCatalog): Set<String>

    fun problems(jar: ArchiveEntries, expected: ForgeFamilyExpectations): List<String>

    fun ownEntry(entry: String, adapters: List<ModAdapter>): Boolean

    companion object {
        fun of(loader: ModLoader): ForgeFamilyMod = when (loader) {
            ModLoader.NEOFORGE -> NeoForgeDistribution
            ModLoader.FORGE -> ForgeDistribution
            ModLoader.FABRIC -> throw IllegalArgumentException("${loader.displayName} is not a Forge-family loader")
        }
    }
}

data class ModAdapter(val id: String, val minecraft: String) : Serializable

data class ForgeFamilyExpectations(
    val modId: String,
    val version: String,
    val adapters: List<ModAdapter>,
    val java: Int,
    val nestedModules: Set<String>,
)
