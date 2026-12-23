package gg.modl.build.proto

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class VerifyProtoAudiences : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val protoSources: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val wireFiles: RegularFileProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val audiences = ProtoAudiences.parse(wireFiles.get().asFile.readText())
        val root = protoSources.get().asFile
        val sources = root.walkTopDown().filter { it.isFile && it.name.endsWith(".proto") }
            .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
        val problems = audiences.problems(sources)
        if (problems.isNotEmpty()) {
            throw GradleException("The Minecraft wire proto files in ${ProtoAudiences.WIRE_FILES} are not a closed set:\n" +
                problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText("${audiences.wireFiles.size} of ${sources.size} proto files are wire files, and they import only wire files\n")
    }
}
