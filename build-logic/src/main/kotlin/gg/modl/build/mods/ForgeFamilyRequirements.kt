package gg.modl.build.mods

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.requirements.PluginRequirement

object ForgeFamilyRequirements {
    fun demandedBy(jar: ArchiveEntries, loader: ModLoader, mod: ForgeFamilyMod, modId: String, adapters: List<ModAdapter>): List<PluginRequirement> {
        val label = mod.metadataPath
        val toml = ParsedModsToml.parse(requireNotNull(jar.text(label)) { "missing $label" }, label)
        val dependencies = toml.tables("dependencies.$modId")
        val (loaderDependencies, others) = dependencies.filterNot { it["modId"] == mod.minecraftMod }.partition { it["modId"] == mod.loaderMod }
        val unstated = others.filterNot { mod.dialect.isOptional(it) && it["versionRange"] == ModsToml.ANY_VERSION }.map { "${it["modId"]} ${it["versionRange"]}" }
        require(unstated.isEmpty()) { "$label depends on $unstated" }
        val range = loaderDependencies.singleOrNull()?.get("versionRange")
        val minimums = range?.let(ModsToml::minimumsOf)
        require(minimums?.size == adapters.size) { "$label must depend once on ${mod.loaderMod} from one version on for each of the ${adapters.size} Minecraft versions, not on $range" }
        return adapters.zip(minimums).flatMap { (adapter, minimum) -> ModRequirements.onServer(loader.serverName(adapter.minecraft), adapter.java, mod.loaderMod, minimum) }
    }
}
