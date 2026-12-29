package gg.modl.build.jar

import gg.modl.build.license.VendoredComponent
import java.io.Serializable

data class PackageRelocation(val pattern: String, val destination: String, val providedBy: String) : Serializable

object PluginRelocations {
    val PROTOBUF = PackageRelocation("com.google.protobuf", "gg.modl.libs.protobuf", providedBy = "PROTOBUF_JAVA")
    val GSON = PackageRelocation("com.google.gson", "gg.modl.libs.gson", providedBy = "GSON")
    val BUF_VALIDATE = PackageRelocation(VendoredComponent.PROTOVALIDATE.packageName, "gg.modl.libs.bufvalidate", providedBy = "PROTO")
    val RE2J = PackageRelocation("com.google.re2j", "gg.modl.libs.re2j", providedBy = "RE2J")

    val ALL = listOf(PROTOBUF, GSON, BUF_VALIDATE, RE2J)

    val SNAKEYAML = PackageRelocation("org.yaml.snakeyaml", "gg.modl.libs.snakeyaml", providedBy = "SNAKEYAML")
    val JAVA_WEBSOCKET = PackageRelocation("org.java_websocket", "gg.modl.libs.websocket", providedBy = "JAVA_WEBSOCKET")
    val LAMP = PackageRelocation("revxrsal.commands", "gg.modl.libs.lamp", providedBy = "LAMP_COMMON")

    val SHARED_CLASS_LOADER_ONLY = listOf(SNAKEYAML, JAVA_WEBSOCKET, LAMP)

    val SHARED_CLASS_LOADER = ALL + SHARED_CLASS_LOADER_ONLY

    val RELOCATED_LIBRARIES: Set<String> = ALL.map(PackageRelocation::providedBy).toSet()

    fun relocates(libraryConstant: String): Boolean = libraryConstant in RELOCATED_LIBRARIES
}
