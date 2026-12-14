package gg.modl.build.fabric

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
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
    abstract val loader: Property<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val adapterJars: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val adapters = adapterJars.files.map(FabricAdapterJar::read).sortedWith(FabricAdapterJar.RELEASE_ORDER)
        if (adapters.isEmpty()) throw GradleException("The Fabric mod has no Minecraft adapters to nest")
        val project = FabricModMetadata.Project(modName.get(), modVersion.get(), authors.get(), url.get(), loader.get())
        val description = FabricModMetadata.Description(project, modDescription.get())
        val output = outputDirectory.get().asFile
        output.mkdirs()
        output.resolve(FabricModLayout.MOD_METADATA).writeText(FabricModMetadata.json(FabricModMetadata.outer(modId.get(), description, adapters)))
    }
}
