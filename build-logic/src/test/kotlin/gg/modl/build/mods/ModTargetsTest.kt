package gg.modl.build.mods

import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class ModTargetsTest {
    @Test
    fun everyLoadersRepositoryTargetsParseInReleaseOrder() {
        ModLoader.entries.forEach { loader ->
            val targets = ModTargets.parse(loader, repositoryTargets(loader), SCHEMA)

            assertTrue(targets.isNotEmpty(), loader.id)
            assertEquals(targets.map { it.minecraft }.distinct(), targets.map { it.minecraft }, loader.id)
        }
    }

    @Test
    fun everyTargetHasItsLoaderBuildInTheCatalogAndNoOtherTargetDoes() {
        val catalog = File(System.getProperty("modl.versionCatalog")).readText()
        ModLoader.entries.forEach { loader ->
            val targets = ModTargets.parse(loader, repositoryTargets(loader), SCHEMA)

            assertEquals(targets.map { it.catalogKey }.toSet(), loader.targetCatalogKeys(catalog), loader.id)
        }
    }

    @Test
    fun theSchemaAllowsExactlyTheSupportKindsTheBuildKnows() {
        val schema = JsonSlurper().parseText(SCHEMA) as Map<*, *>
        val target = schema.path("properties", "targets", "items", "properties")

        assertEquals(PacketEventsSupport.entries.map { it.key }.toSet(), supportKinds(target, "packetEvents"))
        assertEquals(ProxyForwardingSupport.entries.map { it.key }.toSet(), supportKinds(target, "proxyForwarding"))
    }

    @Test
    fun aTargetDerivesItsProjectAndCatalogNames() {
        val target = ModTargets.parse(ModLoader.NEOFORGE, targets(entry("1.21.11", 21, SUPPORTED)), SCHEMA).single()

        assertEquals("v1_21_11", target.projectName)
        assertEquals(":minecraft:platforms:neoforge:v1_21_11", target.projectPath)
        assertEquals("1-21-11", target.catalogKey)
        assertEquals(PacketEventsSupport.SUPPORTED, target.packetEvents)
        assertEquals(ProxyForwardingSupport.SUPPORTED, target.proxyForwarding)
    }

    @Test
    fun aTargetWithoutForwardingNamesWhy() {
        val target = ModTargets.parse(ModLoader.NEOFORGE, targets(entry("26.4", 25, SUPPORTED, """{"support":"unavailable","reason":"no mod"}""")), SCHEMA).single()

        assertEquals(ProxyForwardingSupport.UNAVAILABLE, target.proxyForwarding)
    }

    @Test
    fun aForwardingLimitationWithoutAReasonIsRefused() {
        assertRefused(targets(entry("26.4", 25, SUPPORTED, """{"support":"unavailable"}""")), "targets[0].proxyForwarding has no reason")
    }

    @Test
    fun aTargetWithoutForwardingSupportIsRefused() {
        assertRefused("""{"targets":[{"minecraft":"26.4","java":25,"packetEvents":$SUPPORTED}]}""", "targets[0] has no proxyForwarding")
    }

    @Test
    fun aBrokenTargetNamesTheBuildsItBreaks() {
        val target = ModTargets.parse(ModLoader.FABRIC, targets(entry("26.4", 25, """{"support":"broken","breaks":"<=2.15.1","reason":"disconnects"}""")), SCHEMA).single()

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
        assertRefused(targets(entry("26.2", 25, SUPPORTED), entry("1.21.11", 21, SUPPORTED)), "from the oldest to the newest")
    }

    @Test
    fun anUnknownSupportIsRefused() {
        assertRefused(targets(entry("26.2", 25, """{"support":"maybe"}""")), "matches none of its allowed forms (support 'supported'; support 'unavailable'; support 'broken')")
    }

    @Test
    fun aTargetThatIsNotOneExactReleaseIsRefused() {
        assertRefused(targets(entry("1.21", 21, SUPPORTED).replace("\"1.21\"", "\"1.21.x\"")), "targets[0].minecraft '1.21.x' does not match")
    }

    @Test
    fun aRefusalNamesTheLoadersTargetsFile() {
        assertRefused(targets(entry("1.21", 21, SUPPORTED).replace("\"1.21\"", "\"1.21.x\"")), "minecraft/platforms/neoforge/targets.json")
    }

    private fun assertRefused(json: String, fragment: String) {
        val failure = assertThrows<GradleException> { ModTargets.parse(ModLoader.NEOFORGE, json, SCHEMA) }

        assertTrue(failure.message.orEmpty().contains(fragment), failure.message)
    }

    private fun supportKinds(target: Map<*, *>, field: String): Set<Any?> =
        ((target[field] as Map<*, *>)["oneOf"] as List<*>).map { (it as Map<*, *>).path("properties", "support")["const"] }.toSet()

    private fun Map<*, *>.path(vararg keys: String): Map<*, *> = keys.fold(this) { node, key -> node[key] as Map<*, *> }

    private fun repositoryTargets(loader: ModLoader): String = PLATFORMS.resolve(loader.id).resolve(ModLoader.TARGETS_FILE_NAME).readText()

    private fun entry(minecraft: String, java: Int, packetEvents: String, proxyForwarding: String = SUPPORTED): String =
        """{"minecraft":"$minecraft","java":$java,"packetEvents":$packetEvents,"proxyForwarding":$proxyForwarding}"""

    private fun targets(vararg entries: String): String = """{"targets":[${entries.joinToString(",")}]}"""

    private companion object {
        const val SUPPORTED = """{"support":"supported"}"""
        val PLATFORMS = File(System.getProperty("modl.platformsDirectory"))
        val SCHEMA: String = PLATFORMS.resolve("targets.schema.json").readText()
    }
}
