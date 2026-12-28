package gg.modl.build.mods

import gg.modl.build.ArchiveEntries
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
        val minimum = requireNotNull(range?.let(ModsToml::minimumOf)) { "$label must depend once on ${mod.loaderMod} from one version on, not on $range" }
        return adapters.flatMap { ModRequirements.onServer(loader.serverName(it.minecraft), it.java, mod.loaderMod, minimum) }
    }
}
