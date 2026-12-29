package gg.modl.build.forge

import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.ClassPaths
import gg.modl.build.jar.ModuleHost
import gg.modl.build.mods.ForgeFamilyExpectations
import gg.modl.build.mods.ForgeFamilyJarCheck
import gg.modl.build.mods.ForgeFamilyMod
import gg.modl.build.mods.ModAdapter
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.ModsTomlDialect
import gg.modl.build.version.library
import org.gradle.api.artifacts.VersionCatalog

object ForgeDistribution : ForgeFamilyMod, ForgeFamilyJarCheck {
    private const val NESTED_MIXIN_EXTRAS = "mixinextras-forge"
    private val ADAPTER_PATHS = listOf(ForgeModLayout.ROOT_PACKAGE, ModdedLayout.ADAPTER_PACKAGE).map(ClassPaths::packagePath)

    override val host = ModuleHost.FORGE
    override val adapterArtifact = ModlArtifacts.FORGE_ADAPTER
    override val dialect = ModsTomlDialect.FORGE
    override val metadataPath = ForgeModLayout.MOD_METADATA
    override val moduleName = ForgeModLayout.MODULE_NAME
    override val loaderMod = ForgeModLayout.LOADER_MOD
    override val minecraftMod = ForgeModLayout.MINECRAFT_MOD

    override fun loaderVersionRange(catalog: VersionCatalog): String = ForgeModLayout.LOADER_VERSION_RANGE

    override fun loaderMinimum(loaderBuild: String): String = loaderBuild.substringAfter('-')

    override fun mixinConfigs(adapters: List<ModAdapter>): List<String> = emptyList()

    override fun manifestAttributes(): Map<String, String> = mapOf(ForgeModLayout.MIXIN_CONFIGS_ATTRIBUTE to ForgeModLayout.MIXIN_CONFIG)

    override fun nestedModules(catalog: VersionCatalog): Set<String> =
        setOf(catalog.library(NESTED_MIXIN_EXTRAS).get().module.let { "${it.group}:${it.name}" })

    override fun problems(jar: ArchiveEntries, expected: ForgeFamilyExpectations): List<String> = ForgeModJarCheck(expected).check(jar)

    override fun ownEntry(entry: String, adapters: List<ModAdapter>): Boolean =
        ADAPTER_PATHS.any(entry::startsWith) || entry.startsWith("${ForgeModLayout.JAR_IN_JAR_DIRECTORY}/") || entry == ForgeModLayout.MIXIN_CONFIG ||
            entry == ForgeModLayout.REFMAP || entry == ModsToml.PACK_METADATA
}
