package gg.modl.build.release

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class VerifyDockerJava : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val dockerfile: RegularFileProperty

    @get:Input
    abstract val serverJava: Property<Int>

    @get:Input
    abstract val gradleJava: Property<Int>

    @get:OutputFile
    abstract val report: RegularFileProperty

    init {
        group = "verification"
        description = "Fails when a Dockerfile image runs the server, runs Gradle, or supplies its toolchain on another Java release than modl.serverJava or the Gradle daemon JVM"
    }

    @TaskAction
    fun verify() {
        val file = dockerfile.get().asFile
        val problems = DockerfileJava.problems(file.readText(Charsets.UTF_8), serverJava.get(), gradleJava.get())
        if (problems.isNotEmpty()) {
            throw GradleException("${file.name} does not use the build's Java releases:\n" + problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText("${file.name} runs the server on Java ${serverJava.get()} and Gradle on Java ${gradleJava.get()}\n")
    }
}
