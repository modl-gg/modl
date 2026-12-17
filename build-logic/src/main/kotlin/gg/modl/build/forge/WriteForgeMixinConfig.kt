package gg.modl.build.forge

import gg.modl.build.mods.MixinSources
import gg.modl.build.mods.ModdedLayout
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
abstract class WriteForgeMixinConfig : DefaultTask() {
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
        output.mkdirs()
        val mixins = MixinSources.classes(sources.files, ForgeModLayout.MIXIN_PACKAGE)
        output.resolve(ForgeModLayout.MIXIN_CONFIG).writeText(JsonOutput.prettyPrint(JsonOutput.toJson(mixinConfig(java.get(), mixins))) + "\n")
    }

    companion object {
        fun mixinConfig(java: Int, mixins: List<String>): Map<String, Any> = linkedMapOf(
            "required" to true,
            "minVersion" to ForgeModLayout.MIXIN_MIN_VERSION,
            "package" to ForgeModLayout.MIXIN_PACKAGE,
            "plugin" to ModdedLayout.MIXIN_TARGET_PLUGIN,
            "compatibilityLevel" to "JAVA_$java",
            "refmap" to ForgeModLayout.REFMAP,
            "mixins" to mixins,
            "injectors" to mapOf("defaultRequire" to 1),
        )
    }
}
