package gg.modl.build

import java.io.Serializable

data class PackageRelocation(val pattern: String, val destination: String, val providedBy: String) : Serializable

object PluginRelocations {
    val PROTOBUF = PackageRelocation("com.google.protobuf", "gg.modl.libs.protobuf", providedBy = "PROTOBUF_JAVA")
    val GSON = PackageRelocation("com.google.gson", "gg.modl.libs.gson", providedBy = "GSON")
    val BUF_VALIDATE = PackageRelocation(VendoredComponent.PROTOVALIDATE.packageName, "gg.modl.libs.bufvalidate", providedBy = "PROTO")

    val ALL = listOf(PROTOBUF, GSON, BUF_VALIDATE)

    val SHARED_CLASS_LOADER_ONLY = listOf(
        PackageRelocation("org.yaml.snakeyaml", "gg.modl.libs.snakeyaml", providedBy = "SNAKEYAML"),
        PackageRelocation("org.java_websocket", "gg.modl.libs.websocket", providedBy = "JAVA_WEBSOCKET"),
        PackageRelocation("revxrsal.commands", "gg.modl.libs.lamp", providedBy = "LAMP_COMMON"),
    )

    val SHARED_CLASS_LOADER = ALL + SHARED_CLASS_LOADER_ONLY

    val RELOCATED_LIBRARIES: Set<String> = ALL.map(PackageRelocation::providedBy).toSet()

    fun relocates(libraryConstant: String): Boolean = libraryConstant in RELOCATED_LIBRARIES
}
