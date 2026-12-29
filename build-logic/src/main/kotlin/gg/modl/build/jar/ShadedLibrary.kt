package gg.modl.build.jar

import java.io.Serializable

enum class ShadedLibrary(val catalogAlias: String, val module: String, val license: String, val relocation: PackageRelocation) : Serializable {
    PROTOBUF_JAVA("protobuf-java", "com.google.protobuf:protobuf-java", "protobuf-BSD-3-Clause.txt", PluginRelocations.PROTOBUF),
    GSON("gson", "com.google.code.gson:gson", "gson-Apache-2.0.txt", PluginRelocations.GSON),
    SNAKEYAML("snakeyaml", "org.yaml:snakeyaml", "snakeyaml-Apache-2.0.txt", PluginRelocations.SNAKEYAML),
    JAVA_WEBSOCKET("java-websocket", "org.java-websocket:Java-WebSocket", "java-websocket-MIT.txt", PluginRelocations.JAVA_WEBSOCKET),
    LAMP_COMMON("lamp-common", "io.github.revxrsal:lamp.common", "lamp-MIT.txt", PluginRelocations.LAMP),
    LAMP_BRIGADIER("lamp-brigadier", "io.github.revxrsal:lamp.brigadier", "lamp-MIT.txt", PluginRelocations.LAMP),
    RE2J("re2j", "com.google.re2j:re2j", "re2j-BSD-3-Clause.txt", PluginRelocations.RE2J);

    fun packs(component: String): Boolean = component.startsWith("$module:")

    companion object {
        fun of(component: String): ShadedLibrary? = entries.firstOrNull { it.packs(component) }
    }
}
