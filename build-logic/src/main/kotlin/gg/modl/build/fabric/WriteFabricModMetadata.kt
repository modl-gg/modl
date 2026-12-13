package gg.modl.build.fabric

import groovy.json.JsonOutput
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

@CacheableTask
abstract class WriteFabricModMetadata : DefaultTask() {
    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val modName: Property<String>

    @get:Input
    abstract val modVersion: Property<String>

    @get:Input
    abstract val modDescription: Property<String>

    @get:Input
    abstract val authors: Property<String>

    @get:Input
    abstract val url: Property<String>

    @get:Input
    abstract val minecraft: Property<String>

    @get:Input
    abstract val loader: Property<String>

    @get:Input
    abstract val java: Property<Int>

    @get:Input
    abstract val packetEventsAvailable: Property<Boolean>

    @get:Input
    abstract val refmap: Property<Boolean>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val output = outputDirectory.get().asFile
        output.mkdirs()
        output.resolve(FabricModLayout.MOD_METADATA).writeText(JsonOutput.prettyPrint(JsonOutput.toJson(modMetadata())) + "\n")
        output.resolve(FabricModLayout.MIXIN_CONFIG).writeText(JsonOutput.prettyPrint(JsonOutput.toJson(mixinConfig())) + "\n")
    }

    private fun modMetadata(): Map<String, Any> {
        val metadata = linkedMapOf<String, Any>(
            "schemaVersion" to 1,
            "id" to modId.get(),
            "version" to modVersion.get(),
            "name" to modName.get(),
            "description" to modDescription.get(),
            "authors" to authors.get().split(",").map(String::trim).filter(String::isNotEmpty),
            "contact" to mapOf("homepage" to url.get(), "sources" to url.get(), "issues" to "${url.get()}/issues"),
            "license" to FabricModLayout.LICENSE,
            "environment" to "server",
            "entrypoints" to mapOf("server" to listOf(FabricModLayout.SERVER_ENTRYPOINT)),
            "mixins" to listOf(FabricModLayout.MIXIN_CONFIG),
            "depends" to linkedMapOf(
                "fabricloader" to ">=${loader.get()}",
                "minecraft" to minecraft.get(),
                "java" to ">=${java.get()}",
                "fabric-api" to "*",
            ),
        )
        if (packetEventsAvailable.get()) metadata["recommends"] = mapOf(FabricModLayout.PACKET_EVENTS_MOD to "*")
        return metadata
    }

    private fun mixinConfig(): Map<String, Any> {
        val config = linkedMapOf<String, Any>(
            "required" to true,
            "minVersion" to FabricModLayout.MIXIN_MIN_VERSION,
            "package" to FabricModLayout.MIXIN_PACKAGE,
            "compatibilityLevel" to "JAVA_${java.get()}",
            "server" to mixinClasses(),
            "injectors" to mapOf("defaultRequire" to 1),
        )
        if (refmap.get()) config["refmap"] = FabricModLayout.REFMAP
        return config
    }

    private fun mixinClasses(): List<String> {
        val packagePath = FabricModLayout.MIXIN_PACKAGE.replace('.', File.separatorChar)
        return sources.files.asSequence()
            .flatMap { root -> root.resolve(packagePath).walkTopDown().filter { it.isFile && it.extension == "java" }.map { root.resolve(packagePath) to it } }
            .map { (base, file) -> file.relativeTo(base).path.removeSuffix(".java").replace(File.separatorChar, '.') }
            .sorted()
            .toList()
    }
}
