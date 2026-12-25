package gg.modl.build.sql

import org.gradle.api.GradleException
import java.io.File
import java.io.IOException

data class DockerResult(val exitValue: Int, val output: String, val errors: String)

fun interface DockerCommands {
    fun run(arguments: List<String>): DockerResult
}

class DockerCli(private val program: String = "docker") : DockerCommands {
    override fun run(arguments: List<String>): DockerResult {
        val output = File.createTempFile("modl-docker-", ".out")
        val errors = File.createTempFile("modl-docker-", ".err")
        try {
            val exitValue = await(start(arguments, output, errors))
            return DockerResult(exitValue, output.readText().trim(), errors.readText().trim())
        } finally {
            output.delete()
            errors.delete()
        }
    }

    private fun start(arguments: List<String>, output: File, errors: File): Process = try {
        ProcessBuilder(listOf(program) + arguments).redirectOutput(output).redirectError(errors).start()
    } catch (e: IOException) {
        throw GradleException("The tests on external databases need Docker, but the $program command could not be started", e)
    }

    private fun await(process: Process): Int = try {
        process.waitFor()
    } catch (e: InterruptedException) {
        process.destroy()
        Thread.currentThread().interrupt()
        throw GradleException("Interrupted while waiting for the $program command", e)
    }
}
