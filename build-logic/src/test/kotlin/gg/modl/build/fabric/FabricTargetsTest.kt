package gg.modl.build.fabric

import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class FabricTargetsTest {
    @Test
    fun theRepositoryTargetsParseInReleaseOrder() {
        val targets = FabricTargets.parse(repositoryTargets(), SCHEMA)

        assertTrue(targets.isNotEmpty())
        assertEquals(targets.map { it.minecraft }.distinct(), targets.map { it.minecraft })
    }

    @Test
    fun everyTargetHasAFabricApiVersionAndNoOtherTargetDoes() {
        val targets = FabricTargets.parse(repositoryTargets(), SCHEMA)
        val catalog = File(System.getProperty("modl.versionCatalog")).readText()
        val fabricApiKeys = FABRIC_API_VERSION.findAll(catalog).map { it.groupValues[1] }.toSet()

        assertEquals(targets.map { it.catalogKey }.toSet(), fabricApiKeys)
    }

    @Test
    fun theSchemaAllowsExactlyThePacketEventsSupportKindsTheBuildKnows() {
        val schema = JsonSlurper().parseText(SCHEMA) as Map<*, *>
        val packetEvents = schema.path("properties", "targets", "items", "properties", "packetEvents")
        val kinds = (packetEvents["oneOf"] as List<*>).map { (it as Map<*, *>).path("properties", "support")["const"] }

        assertEquals(PacketEventsSupport.entries.map { it.key }.toSet(), kinds.toSet())
    }

    @Test
    fun aTargetDerivesItsProjectAdapterAndCatalogNames() {
        val target = FabricTargets.parse(targets(entry("1.21.11", 21, """{"support":"supported"}""")), SCHEMA).single()

        assertEquals("v1_21_11", target.projectName)
        assertEquals("modl-fabric-1_21_11", target.adapterId)
        assertEquals("1-21-11", target.catalogKey)
        assertEquals(PacketEventsSupport.SUPPORTED, target.packetEvents)
    }

    @Test
    fun aBrokenTargetNamesTheBuildsItBreaks() {
        val target = FabricTargets.parse(targets(entry("26.4", 25, """{"support":"broken","breaks":"<=2.15.1","reason":"disconnects"}""")), SCHEMA).single()

        assertEquals(PacketEventsSupport.BROKEN, target.packetEvents)
        assertEquals("<=2.15.1", target.packetEventsBreaks)
    }

    @Test
    fun aBrokenTargetWithoutVersionsIsRefused() {
        assertRefused(targets(entry("26.4", 25, """{"support":"broken","reason":"disconnects"}""")), "targets[0].packetEvents has no breaks")
    }

    @Test
    fun aBrokenRangeTheHarnessCannotReadIsRefused() {
        assertRefused(targets(entry("26.4", 25, """{"support":"broken","breaks":"2.15.x","reason":"disconnects"}""")), "targets[0].packetEvents.breaks '2.15.x' does not match")
    }

    @Test
    fun anUnsupportedTargetWithoutAReasonIsRefused() {
        assertRefused(targets(entry("1.20.1", 17, """{"support":"unavailable"}""")), "targets[0].packetEvents has no reason")
    }

    @Test
    fun aBlankReasonIsRefused() {
        assertRefused(targets(entry("1.20.1", 17, """{"support":"unavailable","reason":" "}""")), "targets[0].packetEvents.reason ' ' does not match")
    }

    @Test
    fun aReleaseWithATrailingNewlineIsRefused() {
        assertRefused(targets(entry("1.21.11\\n", 21, """{"support":"supported"}""")), "targets[0].minecraft '1.21.11\n' does not match")
    }

    @Test
    fun aSupportedTargetWithAReasonIsRefused() {
        assertRefused(targets(entry("26.2", 25, """{"support":"supported","reason":"works"}""")), "has the unknown field reason")
    }

    @Test
    fun targetsOutOfReleaseOrderAreRefused() {
        val supported = """{"support":"supported"}"""

        assertRefused(targets(entry("26.2", 25, supported), entry("1.21.11", 21, supported)), "from the oldest to the newest")
    }

    @Test
    fun anUnknownSupportIsRefused() {
        assertRefused(targets(entry("26.2", 25, """{"support":"maybe"}""")), "matches none of its allowed forms (support 'supported'; support 'unavailable'; support 'broken')")
    }

    @Test
    fun aTargetThatIsNotOneExactReleaseIsRefused() {
        assertRefused(targets(entry("1.21", 21, """{"support":"supported"}""").replace("\"1.21\"", "\"1.21.x\"")), "targets[0].minecraft '1.21.x' does not match")
    }

    private fun assertRefused(json: String, fragment: String) {
        val failure = assertThrows<GradleException> { FabricTargets.parse(json, SCHEMA) }

        assertTrue(failure.message.orEmpty().contains(fragment), failure.message)
    }

    private fun Map<*, *>.path(vararg keys: String): Map<*, *> = keys.fold(this) { node, key -> node[key] as Map<*, *> }

    private fun repositoryTargets(): String = File(System.getProperty("modl.fabricTargets")).readText()

    private fun entry(minecraft: String, java: Int, packetEvents: String): String =
        """{"minecraft":"$minecraft","java":$java,"packetEvents":$packetEvents}"""

    private fun targets(vararg entries: String): String = """{"targets":[${entries.joinToString(",")}]}"""

    private companion object {
        val FABRIC_API_VERSION = Regex("(?m)^fabric-api-([0-9-]+)\\s*=")
        val SCHEMA: String = File(System.getProperty("modl.fabricTargetsSchema")).readText()
    }
}
