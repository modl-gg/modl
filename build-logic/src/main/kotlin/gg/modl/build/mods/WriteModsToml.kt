package gg.modl.build.mods

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class WriteModsToml : DefaultTask() {
    @get:Input
    abstract val dialect: Property<ModsTomlDialect>

    @get:Input
    abstract val metadataPath: Property<String>

    @get:Input
    abstract val loaderVersion: Property<String>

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
    abstract val mixinConfigs: ListProperty<String>

    @get:Input
    abstract val dependencies: ListProperty<ModsTomlDependency>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    init {
        mixinConfigs.convention(emptyList())
    }

    @TaskAction
    fun write() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val toml = ModsToml(
            dialect = dialect.get(),
            loaderVersion = loaderVersion.get(),
            license = ModLoader.LICENSE,
            modId = modId.get(),
            version = modVersion.get(),
            displayName = modName.get(),
            description = modDescription.get(),
            authors = authors.get(),
            url = url.get(),
            mixinConfigs = mixinConfigs.get(),
            dependencies = dependencies.get(),
        )
        val file = output.resolve(metadataPath.get())
        file.parentFile.mkdirs()
        file.writeText(toml.write())
        toml.packMetadata()?.let { output.resolve(ModsToml.PACK_METADATA).writeText(it) }
    }
}
