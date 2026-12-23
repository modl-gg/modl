package gg.modl.build.fabric

import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModdedLayout

object FabricModLayout {
    const val MOD_METADATA = "fabric.mod.json"
    const val NESTED_JARS_DIRECTORY = "META-INF/jars"
    const val MIXIN_PACKAGE = ModdedLayout.MIXIN_PACKAGE
    const val MIXIN_MIN_VERSION = "0.8"
    const val SERVER_ENTRYPOINT = "gg.modl.minecraft.fabric.FabricMod"
    const val ADAPTER_CAPABILITY = "modl-fabric-adapter"
    const val ADAPTER_ENTRYPOINT_KEY = "modl:adapter"
    const val ADAPTER_INTERFACE = "gg.modl.minecraft.fabric.FabricAdapter"
    const val ADAPTER_METHOD = "initialize"
    const val ADAPTER_ID_PREFIX = "modl-fabric-"
    const val PACKET_EVENTS_MOD = "packetevents"
    const val FABRIC_API_MOD = "fabric-api"
    const val LOADER_MOD = "fabricloader"
    const val MINECRAFT_MOD = "minecraft"
    const val JAVA_MOD = "java"
    const val FABRIC_PROXY_LITE_MOD = "fabricproxy-lite"
    const val VOICE_CHAT_ENTRYPOINT_KEY = ModdedLayout.SIMPLE_VOICE_CHAT_MOD
    const val VOICE_CHAT_ENTRYPOINT = ModdedLayout.SIMPLE_VOICE_CHAT_PLUGIN
    const val FABRIC_PROXY_LITE_NAME = "FabricProxy-Lite"
    const val LICENSE = ModLoader.LICENSE

    val SERVER_PROVIDED_PACKAGES = listOf(
        "com.google.common",
        "com.mojang.authlib",
        "com.mojang.brigadier",
        "io.netty",
        "net.fabricmc",
        "net.minecraft",
        "org.slf4j",
    )

    fun adapterId(projectName: String): String = ADAPTER_ID_PREFIX + projectName.removePrefix(ModLoader.ADAPTER_PROJECT_PREFIX)

    fun mixinConfig(adapterId: String): String = "$adapterId.mixins.json"

    fun refmap(adapterId: String): String = "$adapterId.refmap.json"

    fun internalName(binaryName: String): String = binaryName.replace('.', '/')
}
