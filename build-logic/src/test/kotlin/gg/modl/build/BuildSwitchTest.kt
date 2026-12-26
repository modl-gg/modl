package gg.modl.build

import org.gradle.api.GradleException
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class BuildSwitchTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun aSwitchWithoutAValueOrWithTrueIsOn() {
        assertTrue(BuildSwitch.parse(NAME, ""))
        assertTrue(BuildSwitch.parse(NAME, "true"))
    }

    @Test
    fun aSwitchWithFalseIsOff() {
        assertFalse(BuildSwitch.parse(NAME, "false"))
    }

    @Test
    fun anyOtherValueIsRefusedWithThePropertyAndTheValue() {
        listOf("yes", "TRUE", "0", " true").forEach { value ->
            val failure = assertThrows<GradleException>(value) { BuildSwitch.parse(NAME, value) }

            assertEquals("-P$NAME=$value is not a build switch value; use -P$NAME, -P$NAME=true, or -P$NAME=false", failure.message)
        }
    }

    @Test
    fun aSwitchThatIsNotPassedIsOff() {
        assertEquals("false", printedSwitch())
        assertEquals("true", printedSwitch("-P$NAME"))
    }

    private fun printedSwitch(vararg arguments: String): String {
        val buildLogic = GradleRunner.create().withPluginClasspath().pluginClasspath
            .joinToString(", ") { "'${it.invariantSeparatorsPath}'" }
        directory.resolve("settings.gradle").writeText("rootProject.name = 'switches'\n")
        directory.resolve("build.gradle").writeText(
            """
            import gg.modl.build.BuildSwitchKt

            buildscript {
                dependencies {
                    classpath files($buildLogic)
                }
            }

            println('switch=' + BuildSwitchKt.buildSwitch(providers, '$NAME').get())
            """.trimIndent()
        )
        val output = GradleRunner.create().withProjectDir(directory).withArguments(listOf("help") + arguments).build().output
        return output.lines().single { it.startsWith("switch=") }.removePrefix("switch=")
    }

    private companion object {
        const val NAME = "modl.example"
    }
}
