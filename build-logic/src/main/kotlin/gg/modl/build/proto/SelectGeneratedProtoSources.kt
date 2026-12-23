package gg.modl.build.proto

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Copying the selected sources is cheaper than storing them")
abstract class SelectGeneratedProtoSources : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generatedSources: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val wireFiles: RegularFileProperty

    @get:Input
    abstract val audience: Property<ProtoAudience>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun select() {
        val audiences = ProtoAudiences.parse(wireFiles.get().asFile.readText())
        val selected = audience.get()
        val root = generatedSources.get().asFile
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        root.walkTopDown().filter { it.isFile && it.name.endsWith(".java") }.forEach { file ->
            val source = file.useLines { ProtoAudiences.generatedSourceOf(it) }
                ?: throw GradleException("${file.relativeTo(root)} does not name the proto file it was generated from")
            if (audiences.of(source) == selected) file.copyTo(output.resolve(file.relativeTo(root)))
        }
    }
}
