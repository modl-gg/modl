package gg.modl.build.mods

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.ModuleHost
import org.gradle.api.artifacts.VersionCatalog
import java.io.Serializable

interface ForgeFamilyMod {
    val host: ModuleHost
    val adapterArtifact: String
    val dialect: ModsTomlDialect
    val metadataPath: String
    val moduleName: String
    val loaderMod: String
    val minecraftMod: String

    fun loaderVersionRange(catalog: VersionCatalog): String

    fun loaderMinimum(loaderBuild: String): String

    fun mixinConfigs(adapters: List<ModAdapter>): List<String>

    fun manifestAttributes(): Map<String, String>

    fun nestedModules(catalog: VersionCatalog): Set<String>
}

interface ForgeFamilyJarCheck {
    fun problems(jar: ArchiveEntries, expected: ForgeFamilyExpectations): List<String>

    fun ownEntry(entry: String, adapters: List<ModAdapter>): Boolean
}

data class ModAdapter(val id: String, val minecraft: String, val java: Int) : Serializable

data class ForgeFamilyExpectations(
    val modId: String,
    val version: String,
    val adapters: List<ModAdapter>,
    val java: Int,
    val nestedModules: Set<String>,
)
