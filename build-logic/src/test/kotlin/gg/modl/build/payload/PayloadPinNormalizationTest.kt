package gg.modl.build.payload

import gg.modl.build.jar.PluginJarContents
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import gg.modl.build.jar.TestJars
import gg.modl.build.linkage.SyntheticClass

class PayloadPinNormalizationTest {
    @TempDir
    lateinit var directory: File

    private val shipped = linkedMapOf(
        "plugin.yml" to "main: gg.modl.app.Entry\n".toByteArray(),
        "$ENTRY.class" to SyntheticClass(ENTRY).calling(HELPER, "help", "()V").bytes(),
        "$HELPER.class" to SyntheticClass(HELPER).bytes(),
        PluginJarContents.EMBEDDED_PAYLOAD_PIN to "first pin\n".toByteArray(),
    )

    @BeforeEach
    fun verifyTheFirstJar() {
        directory.resolve("settings.gradle").writeText("rootProject.name = 'linkage'\n")
        directory.resolve("build.gradle").writeText(buildScript())
        assertEquals(TaskOutcome.SUCCESS, verifyShippedJar())
    }

    @Test
    fun aNewPayloadPinAloneDoesNotRunTheCheckAgain() {
        shipped[PluginJarContents.EMBEDDED_PAYLOAD_PIN] = "second pin\n".toByteArray()

        assertEquals(TaskOutcome.UP_TO_DATE, verifyShippedJar())
    }

    @Test
    fun everyOtherChangeInTheJarRunsTheCheckAgain() {
        val changes = mapOf(
            "$HELPER.class" to SyntheticClass(HELPER).declaring("help", "()V").bytes(),
            "plugin.yml" to "main: gg.modl.app.Entry\napi-version: 1.13\n".toByteArray(),
            "${PluginJarContents.EMBEDDED_PAYLOAD_DIRECTORY}/stray.txt" to "stray\n".toByteArray(),
            "${PluginJarContents.BUNDLED_LIBRARIES_DIRECTORY}/${EmbeddedPayloadPin.FILE_NAME}" to "elsewhere\n".toByteArray(),
        )

        changes.forEach { (entry, content) ->
            shipped[entry] = content
            assertEquals(TaskOutcome.SUCCESS, verifyShippedJar(), entry)
        }
    }

    @Test
    fun aClassThatDisappearsWithANewPinFailsTheCheck() {
        shipped[PluginJarContents.EMBEDDED_PAYLOAD_PIN] = "second pin\n".toByteArray()
        shipped.remove("$HELPER.class")
        shipJar()

        val output = gradle().buildAndFail().output

        assertTrue(output.contains("$ENTRY uses class $HELPER"), output)
    }

    private fun verifyShippedJar(): TaskOutcome? {
        shipJar()
        return gradle().build().task(":$TASK")?.outcome
    }

    private fun shipJar() {
        TestJars.write(directory.resolve(JAR), shipped)
    }

    private fun gradle(): GradleRunner =
        GradleRunner.create().withProjectDir(directory).withArguments(TASK, "--configuration-cache", "--no-watch-fs", "--stacktrace")

    private fun buildScript(): String {
        val buildLogic = GradleRunner.create().withPluginClasspath().pluginClasspath
            .joinToString(", ") { "'${it.invariantSeparatorsPath}'" }
        return """
            import gg.modl.build.payload.PayloadPinNormalization
            import gg.modl.build.linkage.VerifyPlatformLinkage

            buildscript {
                dependencies {
                    classpath files($buildLogic)
                }
            }

            PayloadPinNormalization.INSTANCE.ignoreIn(project)

            tasks.register('$TASK', VerifyPlatformLinkage) {
                pluginJar = layout.projectDirectory.file('$JAR')
                platform('plugin.yml', 8) { }
                report = layout.buildDirectory.file('report.txt')
            }
        """.trimIndent()
    }

    private companion object {
        const val TASK = "verifyPlatformLinkage"
        const val JAR = "plugin.jar"
        const val ENTRY = "gg/modl/app/Entry"
        const val HELPER = "gg/modl/app/Helper"
    }
}
