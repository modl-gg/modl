package gg.modl.build.unicode

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class GenerateUnicodeTables : DefaultTask() {
    @get:Input
    abstract val unicodeVersion: Property<String>

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: DirectoryProperty

    @get:Input
    abstract val checksums: MapProperty<UnicodeSource, String>

    @get:Input
    abstract val resourcePath: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val files = UnicodeSource.readPinned(sources.get().asFile, checksums.get())
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val resource = output.resolve(resourcePath.get())
        resource.parentFile.mkdirs()
        resource.writeBytes(render(unicodeVersion.get(), files))
    }

    companion object {
        fun render(unicodeVersion: String, files: Map<UnicodeSource, String>): ByteArray =
            UnicodeTablesFormat.write(unicodeVersion, NormalizationTables.build(UnicodeCharacterDatabase.parse(files)))
    }
}
