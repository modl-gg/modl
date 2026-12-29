package gg.modl.build.jar

import gg.modl.build.fabric.FabricModLayout
import gg.modl.build.forge.ForgeModLayout
import gg.modl.build.neoforge.NeoForgeModLayout
import org.gradle.api.attributes.Attribute

enum class ModuleHost(val descriptor: String?) {
    ANY(null),
    SPIGOT("plugin.yml"),
    VELOCITY("velocity-plugin.json"),
    BUNGEECORD("bungee.yml"),
    BUNGEE_CHAT(null),
    ADVENTURE_CHAT(null),
    FABRIC(FabricModLayout.MOD_METADATA),
    NEOFORGE(NeoForgeModLayout.MOD_METADATA),
    FORGE(ForgeModLayout.MOD_METADATA),
    MODDED(null),
    GAME_SERVER(null),
    PROXY(null),
    SERVER(null),
    COMPILE_ONLY(null);

    fun isServedBy(hosts: Set<ModuleHost>): Boolean = when (this) {
        ANY -> true
        BUNGEE_CHAT -> SPIGOT in hosts || BUNGEECORD in hosts
        ADVENTURE_CHAT -> SPIGOT in hosts || VELOCITY in hosts
        MODDED -> FABRIC in hosts || NEOFORGE in hosts || FORGE in hosts
        GAME_SERVER -> SPIGOT in hosts || MODDED.isServedBy(hosts)
        PROXY -> VELOCITY in hosts || BUNGEECORD in hosts
        else -> this in hosts
    }

    fun requiredDescriptor(): String = descriptor ?: error("$name modules have no descriptor")

    companion object {
        val ATTRIBUTE: Attribute<String> = Attribute.of("gg.modl.module.host", String::class.java)

        val DESCRIPTORS: Map<String, ModuleHost> = entries.mapNotNull { host -> host.descriptor?.let { it to host } }.toMap()
    }
}
