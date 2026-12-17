package gg.modl.build.forge

import gg.modl.build.mods.ModdedLayout

object ForgeModLayout {
    const val MOD_METADATA = "META-INF/mods.toml"
    const val ROOT_PACKAGE = "gg.modl.minecraft.forge"
    const val MOD_CLASS = "$ROOT_PACKAGE.ForgeMod"
    const val MOD_IDS_CLASS = "$ROOT_PACKAGE.ForgeModIds"
    const val MIXIN_PACKAGE = ModdedLayout.MIXIN_PACKAGE
    const val MIXIN_CONFIG = "modl-forge.mixins.json"
    const val REFMAP = "modl-forge.refmap.json"
    const val NAMED_TO_RUNTIME_RESULT = "namedToIntermediaryMapping"
    const val NAMED_TO_RUNTIME_PROPERTY = "modl.namedToRuntimeMappings"
    const val MIXIN_MIN_VERSION = "0.8"
    const val MIXIN_CONFIGS_ATTRIBUTE = "MixinConfigs"
    const val JAR_IN_JAR_METADATA = "META-INF/jarjar/metadata.json"
    const val JAR_IN_JAR_DIRECTORY = "META-INF/jarjar"
    const val MODULE_NAME = "gg.modl.forge"
    const val LOADER_MOD = "forge"
    const val MINECRAFT_MOD = "minecraft"
    const val LOADER_VERSION_RANGE = "[47,)"
    const val PROXY_COMPATIBLE_FORGE_MOD = "pcf"
    const val PROXY_COMPATIBLE_FORGE_NAME = "Proxy-Compatible-Forge"

    val CHECKS_UNSOUND_ON_OBFUSCATED_PARAMETERS = listOf("OverridingMethodInconsistentArgumentNamesChecker")

    val SERVER_PROVIDED_PACKAGES = listOf(
        "com.google.common",
        "com.llamalad7.mixinextras",
        "com.mojang.authlib",
        "com.mojang.brigadier",
        "com.mojang.datafixers",
        "com.mojang.logging",
        "com.mojang.serialization",
        "cpw.mods",
        "io.netty",
        "it.unimi.dsi.fastutil",
        "net.minecraft",
        "net.minecraftforge",
        "org.objectweb.asm",
        "org.slf4j",
        "org.spongepowered.asm",
    )

    fun modIds(modId: String): Map<String, String> = linkedMapOf(
        "MODL" to modId,
        "MINECRAFT" to MINECRAFT_MOD,
        "LOADER" to LOADER_MOD,
        "PROXY_COMPATIBLE_FORGE" to PROXY_COMPATIBLE_FORGE_MOD,
        "PROXY_COMPATIBLE_FORGE_NAME" to PROXY_COMPATIBLE_FORGE_NAME,
    )

    fun internalName(binaryName: String): String = binaryName.replace('.', '/')
}
