package gg.modl.build.fabric

object FabricModLayout {
    const val MOD_METADATA = "fabric.mod.json"
    const val NESTED_JARS_DIRECTORY = "META-INF/jars"
    const val MIXIN_PACKAGE = "gg.modl.minecraft.fabric.mixin"
    const val MIXIN_MIN_VERSION = "0.8"
    const val SERVER_ENTRYPOINT = "gg.modl.minecraft.fabric.FabricMod"
    const val ADAPTER_CAPABILITY = "modl-fabric-adapter"
    const val ADAPTER_ENTRYPOINT_KEY = "modl:adapter"
    const val ADAPTER_ENTRYPOINT = "gg.modl.minecraft.fabric.ModlFabricAdapter"
    const val ADAPTER_ID_PREFIX = "modl-fabric-"
    const val PACKET_EVENTS_MOD = "packetevents"
    const val FABRIC_API_MOD = "fabric-api"
    const val LOADER_MOD = "fabricloader"
    const val MINECRAFT_MOD = "minecraft"
    const val JAVA_MOD = "java"
    const val LICENSE = "AGPL-3.0-only"
    const val OUTER_ARCHIVE_NAME = "modl-fabric"
    const val BUNDLED_LIBRARIES_DIRECTORY = "modl-libs"
    const val PAYLOAD_PIN_DIRECTORY = "modl-server"
    const val LICENSES_DIRECTORY = "META-INF/licenses"

    val ADAPTER_PROJECT_NAME = Regex("v[0-9]+(_[0-9]+)+")
    val BUNDLED_LICENSES = listOf("cirrus-MIT.txt", "libby-MIT.txt", "signedvelocity-GPL-3.0.txt", "protovalidate-Apache-2.0.txt")

    fun adapterId(projectName: String): String = ADAPTER_ID_PREFIX + projectName.removePrefix("v")

    fun mixinConfig(adapterId: String): String = "$adapterId.mixins.json"

    fun refmap(adapterId: String): String = "$adapterId.refmap.json"
}
