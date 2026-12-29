package gg.modl.build.neoforge

import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.ClassPaths
import gg.modl.build.jar.ModuleHost
import gg.modl.build.mods.ForgeFamilyExpectations
import gg.modl.build.mods.ForgeFamilyJarCheck
import gg.modl.build.mods.ForgeFamilyMod
import gg.modl.build.mods.ModAdapter
import gg.modl.build.mods.ModsTomlDialect
import gg.modl.build.version.version
import org.gradle.api.artifacts.VersionCatalog

object NeoForgeDistribution : ForgeFamilyMod, ForgeFamilyJarCheck {
    private const val OLDEST_FML = "neoforge-fml-oldest"

    override val host = ModuleHost.NEOFORGE
    override val adapterArtifact = ModlArtifacts.NEOFORGE_ADAPTER
    override val dialect = ModsTomlDialect.NEOFORGE
    override val metadataPath = NeoForgeModLayout.MOD_METADATA
    override val moduleName = NeoForgeModLayout.MODULE_NAME
    override val loaderMod = NeoForgeModLayout.LOADER_MOD
    override val minecraftMod = NeoForgeModLayout.MINECRAFT_MOD

    override fun loaderVersionRange(catalog: VersionCatalog): String =
        "[${catalog.version(OLDEST_FML).substringBefore('.')},)"

    override fun loaderMinimum(loaderBuild: String): String = loaderBuild

    override fun mixinConfigs(adapters: List<ModAdapter>): List<String> = adapters.map { NeoForgeModLayout.mixinConfig(it.id) }

    override fun manifestAttributes(): Map<String, String> = emptyMap()

    override fun nestedModules(catalog: VersionCatalog): Set<String> = emptySet()

    override fun problems(jar: ArchiveEntries, expected: ForgeFamilyExpectations): List<String> = NeoForgeModJarCheck(expected).check(jar)

    override fun ownEntry(entry: String, adapters: List<ModAdapter>): Boolean = adapters.any {
        entry.startsWith(ClassPaths.packagePath(NeoForgeModLayout.relocatedRoot(it.id))) ||
            entry == NeoForgeModLayout.mixinConfig(it.id) || entry == NeoForgeModLayout.mixinList(it.id)
    }
}
