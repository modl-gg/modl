package gg.modl.build.fabric

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.TestJars
import gg.modl.build.mods.PacketEventsSupport
import gg.modl.build.requirements.PluginRequirement
import gg.modl.build.requirements.PluginRequirementsCheck
import gg.modl.build.requirements.PluginRequirements
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FabricRequirementsTest {
    @Test
    fun aModDemandsTheJavaTheLoaderAndTheWorkingPacketEventsOfEveryAdapter() {
        assertEquals(emptyList<String>(), problems())
    }

    @Test
    fun aBrokenRangeTheFileLeavesOutIsRefused() {
        assertEquals(listOf("modl-update/requirements.txt does not state 'breaks FABRIC/26.4 packetevents 0 2.15.1', which the jar demands"),
            problems(stated = STATED.filterNot { it is PluginRequirement.Breaks }))
    }

    @Test
    fun aMinecraftVersionWithoutAnAdapterIsRefused() {
        assertContains(problems(stated = STATED + PluginRequirement.Needs("FABRIC/26.5", "java", "25")), "states 'needs FABRIC/26.5 java 25'")
    }

    @Test
    fun anotherJavaThanTheAdaptersIsRefused() {
        val stated = STATED.map { if (it is PluginRequirement.Needs && it.name == "java" && it.server == "FABRIC/26.4") it.copy(minimum = "21") else it }

        assertContains(problems(stated = stated), "does not state 'needs FABRIC/26.4 java 25'")
    }

    @Test
    fun anotherLoaderMinimumThanTheOuterModsOrAnAdaptersIsRefused() {
        assertContains(problems(outerDepends = mapOf(FabricModLayout.LOADER_MOD to ">=0.21.0")), "does not state 'needs FABRIC/1.20.1 fabricloader 0.21.0'")
        assertContains(problems(adapterDepends = mapOf(FabricModLayout.LOADER_MOD to ">=0.21.0")), "does not state 'needs FABRIC/26.4 fabricloader 0.21.0'")
        assertContains(problems(outerDepends = mapOf(FabricModLayout.LOADER_MOD to "~0.20.1")), "must depend on fabricloader from one version on, not on ~0.20.1")
    }

    @Test
    fun aDependencyTheFileCannotStateIsRefused() {
        assertContains(problems(outerDepends = mapOf("cloth-config" to "*")), "depends on {cloth-config=*}")
        assertContains(problems(outerDepends = mapOf(FabricModLayout.FABRIC_API_MOD to ">=0.100.0")), "depends on {fabric-api=>=0.100.0}")
        assertContains(problems(adapterDepends = mapOf("cloth-config" to "*")), "depends on {cloth-config=*}")
    }

    @Test
    fun aBrokenModTheFileCannotStateIsRefused() {
        assertContains(problems(outerBreaks = mapOf("lithium" to "*")), "breaks {lithium=*} on every Minecraft version")
        assertContains(problems(adapterBreaks = mapOf("lithium" to "*")), "breaks lithium *")
        assertContains(problems(adapterBreaks = mapOf(FabricModLayout.PACKET_EVENTS_MOD to "<2.16.0")), "breaks packetevents '<2.16.0'")
    }

    private fun problems(
        stated: List<PluginRequirement> = STATED,
        outerDepends: Map<String, Any> = emptyMap(),
        outerBreaks: Map<String, Any> = emptyMap(),
        adapterDepends: Map<String, Any> = emptyMap(),
        adapterBreaks: Map<String, Any> = emptyMap(),
    ): List<String> {
        val adapters = listOf(
            adapter("1.20.1", 17, FabricModMetadata.PacketEvents(PacketEventsSupport.UNAVAILABLE, null), emptyMap(), emptyMap()),
            adapter("26.4", 25, FabricModMetadata.PacketEvents(PacketEventsSupport.BROKEN, "<=2.15.1"), adapterDepends, adapterBreaks),
        )
        val nested = adapters.map { (name, bytes) -> checkNotNull(FabricAdapterJar.of(ArchiveEntries.read(name, bytes))) }
        val outer = FabricModMetadata.outer("modl", FabricModMetadata.Description(PROJECT, "moderation"), nested)
        val jar = TestJars.archive(
            mapOf(
                FabricModLayout.MOD_METADATA to metadata(outer, outerDepends, outerBreaks),
                PluginRequirements.ENTRY to PluginRequirements(stated).write().toByteArray(),
            ) + adapters.map { (name, bytes) -> "${FabricModLayout.NESTED_JARS_DIRECTORY}/$name" to bytes }
        )
        return PluginRequirementsCheck.problems(jar, FabricRequirements::demandedBy)
    }

    private fun adapter(
        minecraft: String,
        java: Int,
        packetEvents: FabricModMetadata.PacketEvents,
        depends: Map<String, Any>,
        breaks: Map<String, Any>,
    ): Pair<String, ByteArray> {
        val id = FabricModLayout.ADAPTER_ID_PREFIX + minecraft.replace('.', '_')
        val metadata = FabricModMetadata.adapter(PROJECT, FabricModMetadata.Adapter(id, minecraft, java, "gg.modl.Adapter", packetEvents))
        return "$id.jar" to TestJars.zipped(mapOf(FabricModLayout.MOD_METADATA to metadata(metadata, depends, breaks)))
    }

    private fun metadata(metadata: Map<String, Any>, depends: Map<String, Any>, breaks: Map<String, Any>): ByteArray {
        val changed = metadata + ("depends" to relations(metadata, "depends") + depends) + ("breaks" to relations(metadata, "breaks") + breaks)
        return FabricModMetadata.json(changed).toByteArray()
    }

    private fun relations(metadata: Map<String, Any>, kind: String): Map<*, *> = metadata[kind] as? Map<*, *> ?: emptyMap<Any, Any>()

    private fun assertContains(problems: List<String>, fragment: String) {
        assertTrue(problems.any { fragment in it }, "expected a problem containing '$fragment' in $problems")
    }

    private companion object {
        val PROJECT = FabricModMetadata.Project("modl", "3.0.0", "byteful", "https://example.invalid", "0.20.1")
        val STATED = listOf(
            PluginRequirement.Needs("FABRIC/1.20.1", "java", "17"),
            PluginRequirement.Needs("FABRIC/1.20.1", "fabricloader", "0.20.1"),
            PluginRequirement.Needs("FABRIC/26.4", "java", "25"),
            PluginRequirement.Needs("FABRIC/26.4", "fabricloader", "0.20.1"),
            PluginRequirement.Breaks("FABRIC/26.4", "packetevents", "0", "2.15.1"),
        )
    }
}
