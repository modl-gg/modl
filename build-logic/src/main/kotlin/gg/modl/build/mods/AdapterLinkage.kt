package gg.modl.build.mods

import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.linkage.VerifyPlatformLinkage
import gg.modl.build.payload.PayloadPinNormalization
import org.gradle.api.Action
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.ResolvableConfiguration
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.register
import java.io.File

class AdapterLinkage private constructor(
    private val project: Project,
    private val target: ModTarget,
    val shippedModJar: NamedDomainObjectProvider<ResolvableConfiguration>,
) {
    val shippedModFile: Provider<File> = shippedModJar.flatMap { it.elements }.map { it.single().asFile }

    private val gameLibraries = project.configurations.named(COMPILE_CLASSPATH).map { classpath -> classpath.filter { it.isFile } }

    fun verify(
        name: String,
        reached: String,
        pluginJar: Provider<RegularFile>,
        descriptor: String,
        serverPackages: Collection<String>,
        configure: Action<in VerifyPlatformLinkage> = Action {},
        platform: Action<in VerifyPlatformLinkage.Platform> = Action {},
    ): TaskProvider<VerifyPlatformLinkage> {
        val task = project.tasks.register<VerifyPlatformLinkage>(name) {
            group = "verification"
            description = "Verifies that every class $reached reaches loads on Java ${target.java} and links against the libraries " +
                "Minecraft ${target.minecraft} and ${target.loader.displayName} provide"
            this.pluginJar.set(pluginJar)
            report.set(project.layout.buildDirectory.file("$name/report.txt"))
            platform(descriptor, target.java) {
                serverLibraryPackages.addAll(serverPackages)
                serverLibraries.from(gameLibraries)
                platform.execute(this)
            }
            configure.execute(this)
        }
        project.tasks.named(CHECK) { dependsOn(task) }
        return task
    }

    companion object {
        private const val COMPILE_CLASSPATH = "compileClasspath"
        private const val CHECK = "check"
        private const val SHIPPED_MOD = "shippedMod"

        fun of(project: Project, target: ModTarget): AdapterLinkage {
            val shippedMod = project.configurations.dependencyScope(SHIPPED_MOD)
            val shippedModJar = project.configurations.resolvable("${SHIPPED_MOD}Jar") {
                extendsFrom(shippedMod.get())
                isTransitive = false
                attributes { modlArtifact(project.objects, ModlArtifacts.RELEASE_JAR) }
            }
            PayloadPinNormalization.ignoreIn(project)
            project.dependencies.add(SHIPPED_MOD, project.dependencies.project(mapOf("path" to target.loader.distributionPath)))
            return AdapterLinkage(project, target, shippedModJar)
        }
    }
}
