package gg.modl.build

import gg.modl.build.fabric.FabricModLayout
import org.gradle.api.attributes.Attribute

enum class ModuleHost(val descriptor: String?) {
    ANY(null),
    SPIGOT("plugin.yml"),
    VELOCITY("velocity-plugin.json"),
    BUNGEECORD("bungee.yml"),
    FABRIC(FabricModLayout.MOD_METADATA),
    SERVER(null),
    COMPILE_ONLY(null);

    fun requiredDescriptor(): String = descriptor ?: error("$name modules have no descriptor")

    companion object {
        val ATTRIBUTE: Attribute<String> = Attribute.of("gg.modl.module.host", String::class.java)

        val DESCRIPTORS: Map<String, ModuleHost> = entries.mapNotNull { host -> host.descriptor?.let { it to host } }.toMap()
    }
}
