package gg.modl.build.release

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class VerifyCompatibilityShimsTest {
    @TempDir
    lateinit var directory: File

    @BeforeEach
    fun createTheRepository() {
        write(".gitignore", ".gradle/\nbuild/\n")
        write("settings.gradle", "rootProject.name = 'shims'\n")
        write("build.gradle", buildScript())
        write("src/Reader.txt", "reads beta7\n")
        write(LIST, "src/Reader.txt\n")
        git("init", "--quiet")
        git("add", "--all")
    }

    @Test
    fun aListThatMatchesTheRepositoryPasses() {
        assertEquals("$LIST lists 1 shims in 1 files\n", verifiedReport())
    }

    @Test
    fun aFileThatMentionsTheNameWithoutBeingListedIsRefused() {
        write("src/Forgotten.txt", "writes beta7\n")

        val output = gradle().buildAndFail().output

        assertTrue(output.contains("src/Forgotten.txt mentions 'beta7' but $LIST does not list it"), output)
    }

    @Test
    fun aListDeletedWithoutStagingTheDeletionIsGone() {
        assertTrue(directory.resolve(LIST).delete())

        assertEquals("No compatibility shim lists\n", verifiedReport())
    }

    private fun verifiedReport(): String {
        assertEquals(TaskOutcome.SUCCESS, gradle().build().task(":$TASK")?.outcome)
        return directory.resolve("build/report.txt").readText()
    }

    private fun write(path: String, text: String) {
        val file = directory.resolve(path)
        file.parentFile.mkdirs()
        file.writeText(text)
    }

    private fun git(vararg arguments: String) {
        val process = ProcessBuilder(listOf("git") + arguments).directory(directory).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor(), output)
    }

    private fun gradle(): GradleRunner =
        GradleRunner.create().withProjectDir(directory).withArguments(TASK, "--configuration-cache", "--no-watch-fs", "--stacktrace")

    private fun buildScript(): String {
        val buildLogic = GradleRunner.create().withPluginClasspath().pluginClasspath
            .joinToString(", ") { "'${it.invariantSeparatorsPath}'" }
        return """
            import gg.modl.build.release.VerifyCompatibilityShims

            buildscript {
                dependencies {
                    classpath files($buildLogic)
                }
            }

            tasks.register('$TASK', VerifyCompatibilityShims) {
                shimLists.from(fileTree('releases') { include '*-compat.txt' })
                scan(layout.projectDirectory, providers)
                report = layout.buildDirectory.file('report.txt')
            }
        """.trimIndent()
    }

    private companion object {
        const val TASK = "verifyShims"
        const val LIST = "releases/beta7-compat.txt"
    }
}
