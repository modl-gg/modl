package gg.modl.build.fabric

import org.gradle.api.GradleException
import org.gradle.api.Project

class FabricTarget private constructor(val catalogKey: String, val minecraft: String) {
    private val release: List<Int> = minecraft.split('.').map { part ->
        part.toIntOrNull() ?: throw GradleException("Minecraft $minecraft is not a numeric release version")
    }

    val unobfuscated: Boolean
        get() = release[0] >= FIRST_UNOBFUSCATED_MAJOR

    val java: Int
        get() = when {
            unobfuscated -> UNOBFUSCATED_JAVA
            atLeast(1, 20, 5) -> COMPONENTS_JAVA
            else -> LEGACY_JAVA
        }

    val packetEventsAvailable: Boolean
        get() = minecraft in PACKET_EVENTS_RELEASES

    private fun atLeast(vararg version: Int): Boolean {
        for (index in version.indices) {
            val actual = release.getOrElse(index) { 0 }
            if (actual != version[index]) return actual > version[index]
        }
        return true
    }

    companion object {
        private const val MODULE_PREFIX = "v"
        private const val FIRST_UNOBFUSCATED_MAJOR = 26
        private const val UNOBFUSCATED_JAVA = 25
        private const val COMPONENTS_JAVA = 21
        private const val LEGACY_JAVA = 17
        private val PACKET_EVENTS_RELEASES = setOf("1.21.11", "26.2", "26.3")

        fun of(project: Project, minecraftOf: (String) -> String): FabricTarget {
            if (!project.name.startsWith(MODULE_PREFIX)) {
                throw GradleException("Fabric module ${project.path} must be named v<Minecraft version with underscores>, such as v1_21_11")
            }
            val key = project.name.removePrefix(MODULE_PREFIX).replace('_', '-')
            return FabricTarget(key, minecraftOf(key))
        }
    }
}
