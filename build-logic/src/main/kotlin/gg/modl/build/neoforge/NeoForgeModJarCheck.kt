package gg.modl.build.neoforge

import gg.modl.build.ArchiveEntries
import gg.modl.build.linkage.ClassFile
import gg.modl.build.mods.ForgeFamilyExpectations
import gg.modl.build.mods.ModAdapter
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.ModsTomlChecks
import gg.modl.build.mods.VoiceChatPluginCheck
import gg.modl.build.mods.ModuleJarRules
import gg.modl.build.mods.ParsedModsToml

class NeoForgeModJarCheck(private val expected: ForgeFamilyExpectations) {
    fun check(jar: ArchiveEntries): List<String> {
        val toml = jar.text(NeoForgeModLayout.MOD_METADATA) ?: return listOf("missing ${NeoForgeModLayout.MOD_METADATA}")
        val parsed = runCatching { ParsedModsToml.parse(toml, NeoForgeModLayout.MOD_METADATA) }.getOrElse { return listOf(it.message.orEmpty()) }
        return metadataProblems(parsed) + voiceProblems(parsed, jar) + entryProblems(jar) + expected.adapters.flatMap { adapterProblems(jar, it) } +
            outerProblems(jar) + ModuleJarRules.packageProblems(jar, ModLoader.NEOFORGE) +
            ModuleJarRules.classVersionProblems(jar, ModLoader.NEOFORGE, expected.java)
    }

    private fun metadataProblems(toml: ParsedModsToml): List<String> {
        val label = NeoForgeModLayout.MOD_METADATA
        val problems = ModsTomlChecks.commonProblems(label, toml, expected).toMutableList()
        val dependencies = ModsTomlChecks.dependencies(toml, expected.modId)
        val configs = toml.tables("mixins").map { it["config"] }
        val expectedConfigs = expected.adapters.map { NeoForgeModLayout.mixinConfig(it.id) }
        if (configs.toSet() != expectedConfigs.toSet() || configs.size != expectedConfigs.size) {
            problems += "$label lists the mixin configurations $configs, but the adapters need $expectedConfigs"
        }
        val minecraft = dependencies[NeoForgeModLayout.MINECRAFT_MOD]
        val supported = ModsToml.exactVersions(expected.adapters.map(ModAdapter::minecraft))
        if (minecraft?.get("type") != REQUIRED || minecraft["versionRange"] != supported) {
            problems += "$label must require Minecraft $supported, the releases its adapters cover"
        }
        if (dependencies[NeoForgeModLayout.LOADER_MOD]?.get("type") != REQUIRED) problems += "$label must require ${NeoForgeModLayout.LOADER_MOD}"
        return problems
    }

    private fun voiceProblems(toml: ParsedModsToml, jar: ArchiveEntries): List<String> =
        VoiceChatPluginCheck.problems(NeoForgeModLayout.MOD_METADATA, jar, ModsTomlChecks.dependencies(toml, expected.modId)) {
            it["type"] == OPTIONAL
        }

    private fun entryProblems(jar: ArchiveEntries): List<String> {
        val problems = mutableListOf<String>()
        if (!jar.has(ModuleJarRules.classEntry(NeoForgeModLayout.MOD_CLASS))) problems += "missing the mod class ${NeoForgeModLayout.MOD_CLASS}"
        if (!jar.has(ModuleJarRules.classEntry(NeoForgeModLayout.MIXIN_PLUGIN))) problems += "missing the mixin plugin ${NeoForgeModLayout.MIXIN_PLUGIN}"
        val adapters = jar.bytes(ModuleJarRules.classEntry(NeoForgeModLayout.ADAPTERS_CLASS))?.let(ClassFile::parseIfSupported)
            ?: return problems + "missing ${NeoForgeModLayout.ADAPTERS_CLASS}, which maps Minecraft releases to adapters"
        expected.adapters.filterNot { NeoForgeModLayout.adapterClass(it.id) in adapters.stringConstants && it.minecraft in adapters.stringConstants }
            .forEach { problems += "${NeoForgeModLayout.ADAPTERS_CLASS} does not map Minecraft ${it.minecraft} to ${NeoForgeModLayout.adapterClass(it.id)}" }
        jar.classes().keys.filter { entry -> UNRELOCATED_ADAPTER_PATHS.any(entry::startsWith) }
            .forEach { problems += "$it is an adapter class that was not relocated into its version package" }
        return problems
    }

    private fun adapterProblems(jar: ArchiveEntries, adapter: ModAdapter): List<String> {
        val label = "the Minecraft ${adapter.minecraft} adapter"
        val problems = mutableListOf<String>()
        val adapterClass = jar.bytes(ModuleJarRules.classEntry(NeoForgeModLayout.adapterClass(adapter.id)))?.let(ClassFile::parseIfSupported)
        if (adapterClass == null) {
            problems += "$label lacks ${NeoForgeModLayout.adapterClass(adapter.id)}"
        } else if (ADAPTER_INTERFACE_NAME !in adapterClass.interfaces) {
            problems += "${NeoForgeModLayout.adapterClass(adapter.id)} does not implement ${NeoForgeModLayout.ADAPTER_INTERFACE}"
        }
        val configName = NeoForgeModLayout.mixinConfig(adapter.id)
        val config = jar.json(configName) ?: return problems + "$label lacks $configName"
        val expectedConfig = WriteNeoForgeAdapterMixins.mixinConfig(adapter.id, expected.java)
        expectedConfig.filter { (key, value) -> config[key] != value }.forEach { (key, value) -> problems += "$configName must set $key to $value" }
        val list = jar.text(NeoForgeModLayout.mixinList(adapter.id)) ?: return problems + "$label lacks ${NeoForgeModLayout.mixinList(adapter.id)}"
        list.lines().filter(String::isNotEmpty).map { ModuleJarRules.classEntry("${NeoForgeModLayout.mixinPackage(adapter.id)}.$it") }.filterNot(jar::has)
            .forEach { problems += "${NeoForgeModLayout.mixinList(adapter.id)} lists $it, which is not in the jar" }
        return problems
    }

    private fun outerProblems(jar: ArchiveEntries): List<String> {
        val adapterRoots = expected.adapters.map { NeoForgeModLayout.internalName(NeoForgeModLayout.relocatedRoot(it.id)) + "/" }
        val outer = jar.classes().filterKeys { entry -> adapterRoots.none(entry::startsWith) }
        return ModuleJarRules.referenceProblems("the outer mod", outer, GAME_PACKAGES, "only the Minecraft adapters may")
    }

    private companion object {
        const val REQUIRED = "required"
        const val OPTIONAL = "optional"
        val ADAPTER_INTERFACE_NAME = NeoForgeModLayout.internalName(NeoForgeModLayout.ADAPTER_INTERFACE)
        val UNRELOCATED_ADAPTER_PATHS = NeoForgeModLayout.ADAPTER_SOURCE_PACKAGES.map { NeoForgeModLayout.internalName(it) + "/" }
        val GAME_PACKAGES = listOf("net/minecraft/", "net/neoforged/neoforge/", "org/spongepowered/asm/mixin/injection/")
    }
}
