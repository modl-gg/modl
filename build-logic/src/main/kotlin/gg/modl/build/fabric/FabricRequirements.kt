package gg.modl.build.fabric

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModRequirements
import gg.modl.build.requirements.PluginRequirement

object FabricRequirements {
    private const val DEPENDS = "depends"
    private const val BREAKS = "breaks"
    private const val ANY_VERSION = "*"
    private const val AT_LEAST = ">="
    private val STATED_DEPENDENCIES = setOf(FabricModLayout.LOADER_MOD, FabricModLayout.MINECRAFT_MOD, FabricModLayout.JAVA_MOD)

    fun demandedBy(jar: ArchiveEntries): List<PluginRequirement> {
        val outer = metadataOf(jar)
        requireStated(jar.name, outer, STATED_DEPENDENCIES + FabricModLayout.ADAPTER_CAPABILITY)
        val outerBreaks = relations(outer, BREAKS)
        require(outerBreaks.isEmpty()) { "${jar.name} breaks $outerBreaks on every Minecraft version" }
        return nestedAdapters(jar).flatMap { (archive, adapter) ->
            val metadata = metadataOf(archive)
            val server = ModLoader.FABRIC.serverName(adapter.minecraft)
            requireStated(archive.name, metadata, STATED_DEPENDENCIES)
            listOf(loaderMinimum(jar.name, outer), loaderMinimum(archive.name, metadata)).distinct()
                .flatMap { ModRequirements.onServer(server, adapter.java, FabricModLayout.LOADER_MOD, it) } + breaks(archive.name, server, metadata)
        }
    }

    private fun nestedAdapters(jar: ArchiveEntries): List<Pair<ArchiveEntries, FabricAdapterJar>> =
        jar.files.filter(FabricModJarCheck::isNestedJar).sorted().mapNotNull { entry ->
            val archive = ArchiveEntries.read(entry.substringAfterLast('/'), jar.bytes(entry) ?: return@mapNotNull null)
            FabricAdapterJar.of(archive)?.let { archive to it }
        }

    private fun requireStated(label: String, metadata: Map<*, *>, stated: Set<String>) {
        val unstated = relations(metadata, DEPENDS).filterNot { (mod, range) -> mod in stated || mod == FabricModLayout.FABRIC_API_MOD && range == ANY_VERSION }
        require(unstated.isEmpty()) { "$label depends on $unstated" }
    }

    private fun loaderMinimum(label: String, metadata: Map<*, *>): String {
        val range = relations(metadata, DEPENDS)[FabricModLayout.LOADER_MOD] as? String
        require(range != null && range.startsWith(AT_LEAST)) { "$label must depend on ${FabricModLayout.LOADER_MOD} from one version on, not on $range" }
        return range.removePrefix(AT_LEAST)
    }

    private fun breaks(label: String, server: String, metadata: Map<*, *>): List<PluginRequirement> =
        relations(metadata, BREAKS).map { (mod, range) ->
            require(mod == FabricModLayout.PACKET_EVENTS_MOD && range is String) { "$label breaks $mod $range" }
            PluginRequirement.Breaks.of(server, FabricModLayout.PACKET_EVENTS_MOD, range)
        }

    private fun metadataOf(archive: ArchiveEntries): Map<*, *> =
        requireNotNull(archive.json(FabricModLayout.MOD_METADATA)) { "${archive.name} has no readable ${FabricModLayout.MOD_METADATA}" }

    private fun relations(metadata: Map<*, *>, kind: String): Map<*, *> = metadata[kind] as? Map<*, *> ?: emptyMap<Any, Any>()
}
