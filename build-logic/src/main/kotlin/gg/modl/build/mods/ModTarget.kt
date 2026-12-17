package gg.modl.build.mods

import org.gradle.api.GradleException
import org.gradle.api.Project

class ModTarget private constructor(private val spec: ModTargetSpec, val lowestJava: Int) {
    val loader: ModLoader
        get() = spec.loader

    val targetCatalogKey: String
        get() = spec.loader.targetCatalogKey(spec)

    val minecraft: String
        get() = spec.minecraft

    val java: Int
        get() = spec.java

    val projectName: String
        get() = spec.projectName

    val packetEvents: PacketEventsSupport
        get() = spec.packetEvents

    val packetEventsBreaks: String?
        get() = spec.packetEventsBreaks

    val release: MinecraftRelease
        get() = spec.release

    val unobfuscated: Boolean
        get() = spec.release.major >= FIRST_UNOBFUSCATED_MAJOR

    val families: List<String>
        get() = AdapterFamilies.of(spec.release)

    companion object {
        private const val FIRST_UNOBFUSCATED_MAJOR = 26

        fun of(project: Project): ModTarget {
            val loader = ModLoader.of(project.path)
            val targets = ModTargets.read(project.providers, project.layout.settingsDirectory, loader)
            val spec = targets.firstOrNull { it.projectPath == project.path }
                ?: throw GradleException("${loader.displayName} module ${project.path} matches no Minecraft version in ${loader.targetsFile}")
            return ModTarget(spec, targets.minOf(ModTargetSpec::java))
        }
    }
}
