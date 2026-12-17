package gg.modl.build.neoforge

import gg.modl.build.mods.ModdedLayout

object NeoForgeModLayout {
    const val MOD_METADATA = "META-INF/neoforge.mods.toml"
    const val TEST_MOD_ID = "modl_adapter_tests"
    const val ANY_LOADER_VERSION = "[1,)"
    const val STAND_IN_ITEM_TAGS_TEST_TAG = "uses-stand-in-item-tags"
    const val FIRST_MAJOR_VALIDATING_DEV_COMPONENTS = 26
    const val ROOT_PACKAGE = "gg.modl.minecraft.neoforge"
    const val MOD_CLASS = "$ROOT_PACKAGE.NeoForgeMod"
    const val ADAPTER_INTERFACE = "$ROOT_PACKAGE.NeoForgeAdapter"
    const val ADAPTER_METHOD = "initialize"
    const val ADAPTERS_CLASS = "$ROOT_PACKAGE.NeoForgeAdapters"
    const val MOD_IDS_CLASS = "$ROOT_PACKAGE.NeoForgeModIds"
    const val EVENT_BUS_CLASS = "net.neoforged.bus.api.IEventBus"
    const val ADAPTER_SOURCE_PACKAGE = "$ROOT_PACKAGE.adapter"
    const val ADAPTER_CLASS_NAME = "ModlNeoForgeAdapter"
    const val MIXIN_SOURCE_PACKAGE = ModdedLayout.MIXIN_PACKAGE
    const val MIXIN_PLUGIN = "$ROOT_PACKAGE.AdapterMixins"
    const val MIXIN_LISTS_DIRECTORY = "META-INF/modl-mixins"
    const val MIXIN_LIST_SUFFIX = ".txt"
    const val MIXIN_MIN_VERSION = "0.8"
    const val MODULE_NAME = "gg.modl.neoforge"
    const val ARCHIVE_NAME = "modl-neoforge"
    const val LOADER_MOD = "neoforge"
    const val MINECRAFT_MOD = "minecraft"
    const val PROXY_COMPATIBLE_FORGE_MOD = "pcf"
    const val PROXY_COMPATIBLE_FORGE_NAME = "Proxy-Compatible-Forge"
    const val NEOVELOCITY_MOD = "neovelocity"
    const val NEOVELOCITY_NAME = "NeoVelocity"

    private val RELOCATED_NAMES = linkedMapOf(ADAPTER_SOURCE_PACKAGE to "adapter", ModdedLayout.ADAPTER_PACKAGE to ModdedLayout.ID)

    val ADAPTER_SOURCE_PACKAGES: List<String> = RELOCATED_NAMES.keys.toList()

    val SERVER_PROVIDED_PACKAGES = listOf(
        "com.google.common",
        "com.llamalad7.mixinextras",
        "com.mojang.authlib",
        "com.mojang.brigadier",
        "com.mojang.datafixers",
        "com.mojang.logging",
        "com.mojang.serialization",
        "io.netty",
        "it.unimi.dsi.fastutil",
        "net.minecraft",
        "net.neoforged",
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
        "NEOVELOCITY" to NEOVELOCITY_MOD,
        "NEOVELOCITY_NAME" to NEOVELOCITY_NAME,
    )

    fun relocatedRoot(adapterId: String): String = "$ROOT_PACKAGE.$adapterId"

    fun relocated(sourcePackage: String, adapterId: String): String {
        val source = ADAPTER_SOURCE_PACKAGES.single { sourcePackage == it || sourcePackage.startsWith("$it.") }
        return "${relocatedRoot(adapterId)}.${RELOCATED_NAMES.getValue(source)}${sourcePackage.removePrefix(source)}"
    }

    fun adapterClass(adapterId: String): String = "${relocated(ADAPTER_SOURCE_PACKAGE, adapterId)}.$ADAPTER_CLASS_NAME"

    fun mixinPackage(adapterId: String): String = relocated(MIXIN_SOURCE_PACKAGE, adapterId)

    fun mixinConfig(adapterId: String): String = "modl-neoforge-$adapterId.mixins.json"

    fun mixinList(adapterId: String): String = "$MIXIN_LISTS_DIRECTORY/$adapterId$MIXIN_LIST_SUFFIX"

    fun internalName(binaryName: String): String = binaryName.replace('.', '/')
}
