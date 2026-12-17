package gg.modl.build.neoforge

import gg.modl.build.mods.MixinSources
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

@CacheableTask
abstract class WriteNeoForgeAdapterMixins : DefaultTask() {
    @get:Input
    abstract val adapterId: Property<String>

    @get:Input
    abstract val java: Property<Int>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val id = adapterId.get()
        val config = output.resolve(NeoForgeModLayout.mixinConfig(id))
        config.parentFile.mkdirs()
        config.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(mixinConfig(id, java.get()))) + "\n")
        val list = output.resolve(NeoForgeModLayout.mixinList(id))
        list.parentFile.mkdirs()
        list.writeText(MixinSources.classes(sources.files, NeoForgeModLayout.MIXIN_SOURCE_PACKAGE).joinToString("") { "$it\n" })
    }

    companion object {
        fun mixinConfig(adapterId: String, java: Int): Map<String, Any> = linkedMapOf(
            "required" to true,
            "minVersion" to NeoForgeModLayout.MIXIN_MIN_VERSION,
            "package" to NeoForgeModLayout.mixinPackage(adapterId),
            "plugin" to NeoForgeModLayout.MIXIN_PLUGIN,
            "compatibilityLevel" to "JAVA_$java",
            "mixins" to emptyList<String>(),
            "injectors" to mapOf("defaultRequire" to 1),
        )
    }
}
