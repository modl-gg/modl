package gg.modl.build.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class PluginRequirementsTest {
    private val sample = PluginRequirements(
        listOf(
            PluginRequirement.Needs("SPIGOT", PluginRequirements.JAVA, "8"),
            PluginRequirement.Needs("SPIGOT", PluginRequirements.PACKET_EVENTS, "2.15.1"),
            PluginRequirement.Needs("FABRIC/1.21.1", "fabricloader", "0.20.1"),
            PluginRequirement.Breaks("FABRIC/1.21.1", PluginRequirements.PACKET_EVENTS, "2.14.0", "2.15.1"),
        )
    )

    @Test
    fun writesAndReadsTheFormatARunningModlReads() {
        val fixture = File(System.getProperty("modl.pluginRequirementsFixture")).readText()

        assertEquals(fixture, sample.write())
        assertEquals(sample, PluginRequirements.parse(fixture))
    }

    @Test
    fun theReaderLooksForTheSameEntryWithTheSameSizeLimit() {
        val reader = File(System.getProperty("modl.pluginRequirementsReader")).readText()

        assertTrue(reader.contains("String ENTRY = \"${PluginRequirements.ENTRY}\";"), "PluginRequirements.ENTRY is not ${PluginRequirements.ENTRY}")
        assertTrue(reader.contains("int MAX_BYTES = ${PluginRequirements.MAX_BYTES / 1024} * 1024;"), "PluginRequirements.MAX_BYTES is not ${PluginRequirements.MAX_BYTES}")
    }

    @Test
    fun refusesAMalformedFile() {
        val written = sample.write()

        assertRefused(written.replace("requirements 1", "requirements 2"), "is not a \"modl-plugin-requirements 1\" file")
        assertRefused(written.removeSuffix("\n"), "is not a \"modl-plugin-requirements 1\" file")
        assertRefused(written.replace("\n", "\r\n"), "is not a")
        assertRefused(written + "\n", "Malformed line")
        assertRefused(written + "forbids SPIGOT java 9\n", "Malformed line in requirements.txt: 'forbids SPIGOT java 9'")
        assertRefused(written + "needs SPIGOT java\n", "Malformed line")
        assertRefused(written + "needs SPIGOT java 8\n", "repeats [needs SPIGOT java 8]")
        assertRefused(written + "needs VELOCITY java 17+\n", "java '17+' does not fit")
        assertRefused("modl-plugin-requirements 1\n", "")
    }

    @Test
    fun refusesWhatARunningModlCouldNotRead() {
        assertThrows<IllegalArgumentException> { PluginRequirements(emptyList()) }
        assertThrows<IllegalArgumentException> { PluginRequirement.Needs("SPIGOT 1", "java", "8") }
        assertEquals("needs NEOFORGE/26.4 neoforge 26.4.0.34-beta", PluginRequirement.Needs("NEOFORGE/26.4", "neoforge", "26.4.0.34-beta").line)
        assertThrows<IllegalArgumentException> { PluginRequirement.Breaks("NEOFORGE/26.4", "neoforge", "26.4.0.33", "26.4.0.34-beta") }
        val tooLong = PluginRequirements((1..1000).map { PluginRequirement.Needs("FABRIC/1.$it", "java", "21") })
        assertThrows<IllegalArgumentException> { tooLong.write() }
    }

    @Test
    fun aBrokenRangeIsInclusiveAndMayStartAtTheFirstVersion() {
        assertEquals("breaks FABRIC/1.21.1 packetevents 2.14.0 2.15.1", PluginRequirement.Breaks.of("FABRIC/1.21.1", "packetevents", ">=2.14.0 <=2.15.1").line)
        assertEquals("breaks FABRIC/26.4 packetevents 0 2.15.1", PluginRequirement.Breaks.of("FABRIC/26.4", "packetevents", "<=2.15.1").line)
    }

    @Test
    fun aBrokenRangeTheFileCannotHoldIsRefused() {
        listOf("<2.15.1", ">2.14.0 <=2.15.1", ">=2.14.0", "=2.15.1", "2.15.1", "<=2.15.1 >=2.14.0", ">=2.14.0 <=2.15.1 <=2.16.0", "*").forEach { range ->
            val refusal = assertThrows<IllegalArgumentException>(range) { PluginRequirement.Breaks.of("FABRIC/26.4", "packetevents", range) }

            assertTrue(refusal.message.orEmpty().contains("FABRIC/26.4 breaks packetevents '$range'"), refusal.message)
        }
    }

    private fun assertRefused(text: String, fragment: String) {
        val refusal = assertThrows<IllegalArgumentException> { PluginRequirements.parse(text) }

        assertTrue(refusal.message.orEmpty().contains(fragment), refusal.message)
    }
}
