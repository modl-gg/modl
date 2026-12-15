package gg.modl.build.fabric

import org.gradle.api.GradleException
import org.gradle.api.Project

class FabricTarget private constructor(private val spec: FabricTargetSpec) {
    val catalogKey: String
        get() = spec.catalogKey

    val minecraft: String
        get() = spec.minecraft

    val java: Int
        get() = spec.java

    val packetEvents: PacketEventsSupport
        get() = spec.packetEvents

    val packetEventsBreaks: String?
        get() = spec.packetEventsBreaks

    val unobfuscated: Boolean
        get() = spec.release[0] >= FIRST_UNOBFUSCATED_MAJOR

    companion object {
        private const val FIRST_UNOBFUSCATED_MAJOR = 26

        fun of(project: Project, targets: List<FabricTargetSpec>): FabricTarget =
            targets.firstOrNull { it.projectName == project.name }?.let(::FabricTarget)
                ?: throw GradleException("Fabric module ${project.path} matches no Minecraft version in ${FabricTargets.FILE}")
    }
}
