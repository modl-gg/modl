package gg.modl.build.requirements

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class WritePluginRequirementsTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun writesTheFileWithTheConfigurationCacheAndRunsAgainOnlyForOtherRequirements() {
        directory.resolve("settings.gradle").writeText("rootProject.name = 'requirements'\n")
        directory.resolve("build.gradle").writeText(buildScript())

        assertEquals(TaskOutcome.SUCCESS, outcome("8"))
        assertEquals("modl-plugin-requirements 1\nneeds SPIGOT java 8\n", directory.resolve("build/out/requirements.txt").readText())
        assertEquals(TaskOutcome.UP_TO_DATE, outcome("8"))
        assertEquals(TaskOutcome.SUCCESS, outcome("11"))
        directory.resolve("build").deleteRecursively()
        assertEquals(TaskOutcome.FROM_CACHE, outcome("8"))
    }

    @Test
    fun aRequirementTheFileCannotHoldFailsTheBuild() {
        directory.resolve("settings.gradle").writeText("rootProject.name = 'requirements'\n")
        directory.resolve("build.gradle").writeText(buildScript())

        val output = gradle("21-ea").buildAndFail().output

        assertTrue(output.contains("java '21-ea' does not fit in requirements.txt"), output)
    }

    private fun outcome(java: String): TaskOutcome? = gradle(java).build().task(":$TASK")?.outcome

    private fun gradle(java: String): GradleRunner = GradleRunner.create().withProjectDir(directory).withArguments(
        TASK, "-Pjava=$java", "--configuration-cache", "--build-cache", "--no-watch-fs", "-g", directory.resolve("gradle-home").path,
    )

    private fun buildScript(): String {
        val buildLogic = GradleRunner.create().withPluginClasspath().pluginClasspath
            .joinToString(", ") { "'${it.invariantSeparatorsPath}'" }
        return """
            import gg.modl.build.requirements.PluginRequirement
            import gg.modl.build.requirements.WritePluginRequirements

            buildscript {
                dependencies {
                    classpath files($buildLogic)
                }
            }

            tasks.register('$TASK', WritePluginRequirements) {
                requirements = providers.gradleProperty('java').map { [new PluginRequirement.Needs('SPIGOT', 'java', it)] }
                outputDirectory = layout.buildDirectory.dir('out')
            }
        """.trimIndent()
    }

    private companion object {
        const val TASK = "pluginRequirements"
    }
}
