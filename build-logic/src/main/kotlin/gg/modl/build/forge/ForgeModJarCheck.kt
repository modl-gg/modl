package gg.modl.build.forge

import gg.modl.build.ArchiveEntries
import gg.modl.build.PluginJarContents
import gg.modl.build.mods.ForgeFamilyExpectations
import gg.modl.build.mods.ModAdapter
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.ModsTomlChecks
import gg.modl.build.mods.VoiceChatPluginCheck
import gg.modl.build.mods.ModuleJarRules
import gg.modl.build.mods.ParsedModsToml
import java.io.ByteArrayInputStream
import java.util.jar.Manifest

class ForgeModJarCheck(private val expected: ForgeFamilyExpectations) {

    fun check(jar: ArchiveEntries): List<String> {
        val toml = jar.text(ForgeModLayout.MOD_METADATA) ?: return listOf("missing ${ForgeModLayout.MOD_METADATA}")
        val parsed = runCatching { ParsedModsToml.parse(toml, ForgeModLayout.MOD_METADATA) }.getOrElse { return listOf(it.message.orEmpty()) }
        return metadataProblems(parsed) + voiceProblems(parsed, jar) + packProblems(jar) + mixinProblems(jar) + nestedJarProblems(jar) +
            ModuleJarRules.packageProblems(jar, ModLoader.FORGE) + ModuleJarRules.classVersionProblems(jar, ModLoader.FORGE, expected.java)
    }

    private fun metadataProblems(toml: ParsedModsToml): List<String> {
        val label = ForgeModLayout.MOD_METADATA
        val problems = mutableListOf<String>()
        if (toml.root["loaderVersion"] != ForgeModLayout.LOADER_VERSION_RANGE) problems += "$label must accept the loader ${ForgeModLayout.LOADER_VERSION_RANGE}"
        if (toml.tables("mixins").isNotEmpty()) problems += "$label must not list mixins; Forge reads them from the manifest"
        problems += ModsTomlChecks.commonProblems(label, toml, expected)
        val dependencies = ModsTomlChecks.dependencies(toml, expected.modId)
        val minecraft = ModsToml.exactVersions(expected.adapters.map(ModAdapter::minecraft))
        if (dependencies[ForgeModLayout.MINECRAFT_MOD]?.get("mandatory") != MANDATORY || dependencies[ForgeModLayout.MINECRAFT_MOD]?.get("versionRange") != minecraft) {
            problems += "$label must require Minecraft $minecraft"
        }
        if (dependencies[ForgeModLayout.LOADER_MOD]?.get("mandatory") != MANDATORY) problems += "$label must require ${ForgeModLayout.LOADER_MOD}"
        return problems
    }

    private fun voiceProblems(toml: ParsedModsToml, jar: ArchiveEntries): List<String> =
        VoiceChatPluginCheck.problems(ForgeModLayout.MOD_METADATA, jar, ModsTomlChecks.dependencies(toml, expected.modId)) {
            it["mandatory"] == NOT_MANDATORY
        }

    private fun packProblems(jar: ArchiveEntries): List<String> =
        if (jar.json(ModsToml.PACK_METADATA)?.get("pack") is Map<*, *>) emptyList() else listOf("missing ${ModsToml.PACK_METADATA}, which Forge needs to load the mod's resources")

    private fun mixinProblems(jar: ArchiveEntries): List<String> {
        val problems = mutableListOf<String>()
        val manifest = jar.bytes(PluginJarContents.MANIFEST)?.let { Manifest(ByteArrayInputStream(it)) }
        if (manifest?.mainAttributes?.getValue(ForgeModLayout.MIXIN_CONFIGS_ATTRIBUTE) != ForgeModLayout.MIXIN_CONFIG) {
            problems += "the manifest must name ${ForgeModLayout.MIXIN_CONFIG} in ${ForgeModLayout.MIXIN_CONFIGS_ATTRIBUTE}"
        }
        if (!jar.has(ModuleJarRules.classEntry(ForgeModLayout.MOD_CLASS))) problems += "missing the mod class ${ForgeModLayout.MOD_CLASS}"
        if (!jar.has(ModuleJarRules.classEntry(ModdedLayout.MIXIN_TARGET_PLUGIN))) problems += "missing the mixin plugin ${ModdedLayout.MIXIN_TARGET_PLUGIN}"
        val config = jar.json(ForgeModLayout.MIXIN_CONFIG) ?: return problems + "missing ${ForgeModLayout.MIXIN_CONFIG}"
        val mixins = (config["mixins"] as? List<*>).orEmpty().filterIsInstance<String>()
        WriteForgeMixinConfig.mixinConfig(expected.java, mixins).filter { (key, value) -> config[key] != value }
            .forEach { (key, value) -> problems += "${ForgeModLayout.MIXIN_CONFIG} must set $key to $value" }
        mixins.map { ModuleJarRules.classEntry("${ForgeModLayout.MIXIN_PACKAGE}.$it") }.filterNot(jar::has)
            .forEach { problems += "${ForgeModLayout.MIXIN_CONFIG} lists $it, which is not in the jar" }
        if (mixins.isNotEmpty() && !jar.has(ForgeModLayout.REFMAP)) problems += "missing ${ForgeModLayout.REFMAP}; Forge runs the mixins against SRG names"
        return problems
    }

    private fun nestedJarProblems(jar: ArchiveEntries): List<String> {
        val metadata = jar.json(ForgeModLayout.JAR_IN_JAR_METADATA) ?: return listOf("missing ${ForgeModLayout.JAR_IN_JAR_METADATA}")
        val problems = mutableListOf<String>()
        val nested = (metadata["jars"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
        val modules = nested.mapNotNull { entry -> (entry["identifier"] as? Map<*, *>)?.let { "${it["group"]}:${it["artifact"]}" } }.toSet()
        if (modules != expected.nestedModules) problems += "${ForgeModLayout.JAR_IN_JAR_METADATA} nests $modules, not ${expected.nestedModules}"
        nested.mapNotNull { it["path"] as? String }.filterNot(jar::has).forEach { problems += "${ForgeModLayout.JAR_IN_JAR_METADATA} names $it, which is not in the jar" }
        return problems
    }

    private companion object {
        const val MANDATORY = "true"
        const val NOT_MANDATORY = "false"
    }
}
