package gg.modl.build.domains

import gg.modl.build.PinnedGzipFile
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class GenerateTopLevelDomains : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val source: RegularFileProperty

    @get:Input
    abstract val sha256: Property<String>

    @get:Input
    abstract val resourcePath: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val list = TopLevelDomainList.parse(PinnedGzipFile.read(source.get().asFile, sha256.get()))
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val resource = output.resolve(resourcePath.get())
        resource.parentFile.mkdirs()
        resource.writeBytes(list.render())
    }
}
