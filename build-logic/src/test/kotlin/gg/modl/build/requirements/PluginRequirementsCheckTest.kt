package gg.modl.build.requirements

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.TestJars
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PluginRequirementsCheckTest {
    private val java = PluginRequirement.Needs("SPIGOT", "java", "8")
    private val velocity = PluginRequirement.Needs("VELOCITY", "java", "17")

    @Test
    fun aFileThatStatesExactlyWhatTheJarDemandsPasses() {
        assertEquals(emptyList<String>(), problems(jar(java, velocity), listOf(velocity, java, java)))
    }

    @Test
    fun aJarWithoutTheFileIsRefused() {
        assertEquals(listOf("missing modl-update/requirements.txt"), problems(TestJars.archive(mapOf("plugin.yml" to ByteArray(0))), listOf(java)))
    }

    @Test
    fun aFileThatDoesNotParseIsRefused() {
        val problems = problems(TestJars.archive(mapOf(PluginRequirements.ENTRY to "needs SPIGOT java 8\n".toByteArray())), listOf(java))

        assertEquals(listOf("modl-update/requirements.txt: requirements.txt is not a \"modl-plugin-requirements 1\" file"), problems)
    }

    @Test
    fun aServerTheFileLeavesOutIsRefused() {
        assertEquals(listOf("modl-update/requirements.txt does not state 'needs VELOCITY java 17', which the jar demands"), problems(jar(java), listOf(java, velocity)))
    }

    @Test
    fun aServerTheJarDoesNotSupportIsRefused() {
        assertEquals(listOf("modl-update/requirements.txt states 'needs VELOCITY java 17', which the jar does not demand"), problems(jar(java, velocity), listOf(java)))
    }

    @Test
    fun anotherMinimumThanTheJarsIsRefused() {
        assertEquals(2, problems(jar(java), listOf(java.copy(minimum = "11"))).size)
    }

    @Test
    fun aDemandTheFileCannotStateIsRefused() {
        val problems = PluginRequirementsCheck.problems(jar(java)) { throw IllegalArgumentException("fabric.mod.json depends on {cloth-config=*}") }

        assertTrue(problems.single().endsWith("cannot state what the jar demands: fabric.mod.json depends on {cloth-config=*}"), problems.toString())
    }

    private fun problems(jar: ArchiveEntries, demanded: List<PluginRequirement>): List<String> = PluginRequirementsCheck.problems(jar) { demanded }

    private fun jar(vararg stated: PluginRequirement): ArchiveEntries =
        TestJars.archive(mapOf(PluginRequirements.ENTRY to PluginRequirements(stated.toList()).write().toByteArray()))
}
