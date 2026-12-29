package gg.modl.build.mods

import gg.modl.build.jar.ShadedLibrary
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.DependencyScopeConfiguration
import org.gradle.api.attributes.Bundling
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.gradle.api.attributes.java.TargetJvmVersion
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.named

class ModlClasspath private constructor(val dependencies: Provider<DependencyScopeConfiguration>, val classpath: Provider<out Configuration>) {
    companion object {
        const val DEPENDENCIES = "modlCompile"

        val ANNOTATIONS = listOf(mapOf("group" to "org.jspecify"))

        const val PROTO_PROJECT = ":proto"

        val ADAPTER_MODULES = listOf(
            ModdedLayout.OUTER_PROJECT,
            ":minecraft:core",
            ":minecraft:api",
            ":minecraft:server-features",
            ":minecraft:platforms:voice-svc",
            ":minecraft:platforms:voice-plasmo",
            ":libs:cirrus:cirrus-common",
            ":libs:libby:libby-core",
        )

        val ADAPTER_PROJECTS = ADAPTER_MODULES + PROTO_PROJECT

        val MOD_LIBRARIES = ShadedLibrary.entries.map(ShadedLibrary::catalogAlias)

        val PLATFORM_LIBRARIES = listOf("packetevents-api", "adventure-api")

        val ADAPTER_LIBRARIES = MOD_LIBRARIES + PLATFORM_LIBRARIES

        private val LOADER_PROVIDED = listOf(
            mapOf("group" to "org.slf4j"),
            mapOf("group" to "com.google.guava"),
            mapOf("group" to "com.google.errorprone"),
            mapOf("group" to "org.jspecify"),
            mapOf("group" to "com.mojang", "module" to "brigadier"),
        )

        fun compile(project: Project, java: Int): ModlClasspath {
            val dependencies = project.configurations.dependencyScope(DEPENDENCIES)
            val classpath = project.configurations.resolvable("${DEPENDENCIES}Classpath") {
                extendsFrom(dependencies.get())
                attributes {
                    attribute(Usage.USAGE_ATTRIBUTE, project.objects.named(Usage.JAVA_API))
                    attribute(Category.CATEGORY_ATTRIBUTE, project.objects.named(Category.LIBRARY))
                    attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, project.objects.named(LibraryElements.JAR))
                    attribute(Bundling.BUNDLING_ATTRIBUTE, project.objects.named(Bundling.EXTERNAL))
                    attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, java)
                }
            }
            return ModlClasspath(dependencies, classpath)
        }

        fun excludeLoaderProvided(configuration: Configuration) {
            LOADER_PROVIDED.forEach(configuration::exclude)
        }
    }
}
