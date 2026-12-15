package gg.modl.build.fabric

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
abstract class WriteFabricAdapterMetadata : DefaultTask() {
    @get:Input
    abstract val adapterId: Property<String>

    @get:Input
    abstract val modName: Property<String>

    @get:Input
    abstract val modVersion: Property<String>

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
        output.deleteRecursively()
        output.mkdirs()
        val project = FabricModMetadata.Project(modName.get(), modVersion.get(), authors.get(), url.get(), loader.get())
        val adapter = FabricModMetadata.Adapter(adapterId.get(), minecraft.get(), java.get(), packetEventsAvailable.get())
        output.resolve(FabricModLayout.MOD_METADATA).writeText(FabricModMetadata.json(FabricModMetadata.adapter(project, adapter)))
        output.resolve(FabricModLayout.mixinConfig(adapter.id))
            .writeText(FabricModMetadata.json(FabricModMetadata.mixinConfig(adapter, mixinClasses(), refmap.get())))
    }

    private fun mixinClasses(): List<String> {
        val packagePath = FabricModLayout.MIXIN_PACKAGE.replace('.', File.separatorChar)
        return sources.files.asSequence()
            .map { root -> root.resolve(packagePath) }
            .flatMap { base -> base.walkTopDown().filter { it.isFile && it.extension == "java" }.map { base to it } }
            .map { (base, file) -> file.relativeTo(base).path.removeSuffix(".java").replace(File.separatorChar, '.') }
            .sorted()
            .toList()
    }
}
