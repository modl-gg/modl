package gg.modl.build.fabric

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class FabricTargetsTest {
    @Test
    fun theRepositoryTargetsParseInReleaseOrder() {
        val targets = FabricTargets.parse(File(System.getProperty("modl.fabricTargets")).readText())

        assertTrue(targets.isNotEmpty())
        assertEquals(targets.map { it.minecraft }.distinct(), targets.map { it.minecraft })
    }

    @Test
    fun everyTargetHasAFabricApiVersionAndNoOtherTargetDoes() {
        val targets = FabricTargets.parse(File(System.getProperty("modl.fabricTargets")).readText())
        val catalog = File(System.getProperty("modl.versionCatalog")).readText()
        val fabricApiKeys = FABRIC_API_VERSION.findAll(catalog).map { it.groupValues[1] }.toSet()

        assertEquals(targets.map { it.catalogKey }.toSet(), fabricApiKeys)
    }

    @Test
    fun aTargetDerivesItsProjectAdapterAndCatalogNames() {
        val target = FabricTargets.parse(targets(entry("1.21.11", 21, """{"support":"supported"}"""))).single()

        assertEquals("v1_21_11", target.projectName)
        assertEquals("modl-fabric-1_21_11", target.adapterId)
        assertEquals("1-21-11", target.catalogKey)
        assertEquals(PacketEventsSupport.SUPPORTED, target.packetEvents)
    }

    @Test
    fun aBrokenTargetNamesTheBuildsItBreaks() {
        val target = FabricTargets.parse(targets(entry("26.4", 25, """{"support":"broken","breaks":"<=2.15.1","reason":"disconnects"}"""))).single()

        assertEquals(PacketEventsSupport.BROKEN, target.packetEvents)
        assertEquals("<=2.15.1", target.packetEventsBreaks)
    }

    @Test
    fun aBrokenTargetWithoutVersionsIsRefused() {
        assertRefused(targets(entry("26.4", 25, """{"support":"broken","reason":"disconnects"}""")), "exactly when its support is broken")
    }

    @Test
    fun anUnsupportedTargetWithoutAReasonIsRefused() {
        assertRefused(targets(entry("1.20.1", 17, """{"support":"unavailable"}""")), "must give the reason")
    }

    @Test
    fun targetsOutOfReleaseOrderAreRefused() {
        val supported = """{"support":"supported"}"""

        assertRefused(targets(entry("26.2", 25, supported), entry("1.21.11", 21, supported)), "from the oldest to the newest")
    }

    @Test
    fun anUnknownSupportIsRefused() {
        assertRefused(targets(entry("26.2", 25, """{"support":"maybe"}""")), "is not one of")
    }

    private fun assertRefused(json: String, fragment: String) {
        val failure = assertThrows<GradleException> { FabricTargets.parse(json) }

        assertTrue(failure.message.orEmpty().contains(fragment), failure.message)
    }

    private fun entry(minecraft: String, java: Int, packetEvents: String): String =
        """{"minecraft":"$minecraft","java":$java,"packetEvents":$packetEvents}"""

    private fun targets(vararg entries: String): String = """{"targets":[${entries.joinToString(",")}]}"""

    private companion object {
        val FABRIC_API_VERSION = Regex("(?m)^fabric-api-([0-9-]+)\\s*=")
    }
}
