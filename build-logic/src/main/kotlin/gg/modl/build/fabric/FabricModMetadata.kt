package gg.modl.build.fabric

import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.PacketEventsSupport
import groovy.json.JsonOutput

object FabricModMetadata {
    data class Project(val name: String, val version: String, val authors: String, val url: String, val loader: String)

    data class Description(val project: Project, val description: String)

    data class PacketEvents(val support: PacketEventsSupport, val breaks: String?)

    data class Adapter(val id: String, val minecraft: String, val java: Int, val entrypoint: String, val packetEvents: PacketEvents)

    fun outer(modId: String, described: Description, adapters: List<FabricAdapterJar>): Map<String, Any> {
        val mod = described.project
        return linkedMapOf(
            "schemaVersion" to 1,
            "id" to modId,
            "version" to mod.version,
            "name" to mod.name,
            "description" to described.description,
            "authors" to authorsOf(mod),
            "contact" to contactOf(mod),
            "license" to FabricModLayout.LICENSE,
            "environment" to "server",
            "entrypoints" to linkedMapOf(
                "server" to listOf(FabricModLayout.SERVER_ENTRYPOINT),
                FabricModLayout.VOICE_CHAT_ENTRYPOINT_KEY to listOf(FabricModLayout.VOICE_CHAT_ENTRYPOINT),
            ),
            "jars" to adapters.map { mapOf("file" to it.nestedPath) },
            "depends" to linkedMapOf(
                FabricModLayout.LOADER_MOD to ">=${mod.loader}",
                FabricModLayout.MINECRAFT_MOD to adapters.map(FabricAdapterJar::minecraft),
                FabricModLayout.JAVA_MOD to ">=${adapters.minOf(FabricAdapterJar::java)}",
                FabricModLayout.FABRIC_API_MOD to "*",
                FabricModLayout.ADAPTER_CAPABILITY to mod.version,
            ),
            "suggests" to linkedMapOf(
                FabricModLayout.FABRIC_PROXY_LITE_MOD to "*",
                ModdedLayout.SIMPLE_VOICE_CHAT_MOD to "*",
                ModdedLayout.PLASMO_VOICE_MOD to "*",
            ),
        )
    }

    fun adapter(mod: Project, adapter: Adapter): Map<String, Any> {
        val metadata = linkedMapOf<String, Any>(
            "schemaVersion" to 1,
            "id" to adapter.id,
            "version" to mod.version,
            "name" to "${mod.name} for Minecraft ${adapter.minecraft}",
            "description" to "The part of ${mod.name} that runs on Minecraft ${adapter.minecraft}",
            "authors" to authorsOf(mod),
            "contact" to contactOf(mod),
            "license" to FabricModLayout.LICENSE,
            "environment" to "server",
            "provides" to listOf(FabricModLayout.ADAPTER_CAPABILITY),
            "entrypoints" to mapOf(FabricModLayout.ADAPTER_ENTRYPOINT_KEY to listOf(adapter.entrypoint)),
            "mixins" to listOf(FabricModLayout.mixinConfig(adapter.id)),
            "depends" to linkedMapOf(
                FabricModLayout.LOADER_MOD to ">=${mod.loader}",
                FabricModLayout.MINECRAFT_MOD to adapter.minecraft,
                FabricModLayout.JAVA_MOD to ">=${adapter.java}",
                FabricModLayout.FABRIC_API_MOD to "*",
            ),
        )
        when (adapter.packetEvents.support) {
            PacketEventsSupport.SUPPORTED -> metadata["recommends"] = mapOf(FabricModLayout.PACKET_EVENTS_MOD to "*")
            PacketEventsSupport.BROKEN -> metadata["breaks"] = mapOf(FabricModLayout.PACKET_EVENTS_MOD to checkNotNull(adapter.packetEvents.breaks))
            PacketEventsSupport.UNAVAILABLE -> Unit
        }
        return metadata
    }

    fun mixinConfig(adapter: Adapter, mixins: List<String>, refmap: Boolean): Map<String, Any> {
        val config = linkedMapOf<String, Any>(
            "required" to true,
            "minVersion" to FabricModLayout.MIXIN_MIN_VERSION,
            "package" to FabricModLayout.MIXIN_PACKAGE,
            "plugin" to ModdedLayout.MIXIN_TARGET_PLUGIN,
            "compatibilityLevel" to "JAVA_${adapter.java}",
            "server" to mixins,
            "injectors" to mapOf("defaultRequire" to 1),
        )
        if (refmap) config["refmap"] = FabricModLayout.refmap(adapter.id)
        return config
    }

    fun json(value: Any): String = JsonOutput.prettyPrint(JsonOutput.toJson(value)) + "\n"

    private fun authorsOf(mod: Project): List<String> = mod.authors.split(",").map(String::trim).filter(String::isNotEmpty)

    private fun contactOf(mod: Project): Map<String, String> =
        mapOf("homepage" to mod.url, "sources" to mod.url, "issues" to "${mod.url}/issues")
}
