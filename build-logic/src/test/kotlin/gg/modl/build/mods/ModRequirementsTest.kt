package gg.modl.build.mods

import gg.modl.build.requirements.PluginRequirement
import gg.modl.build.requirements.PluginRequirements
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class ModRequirementsTest {
    @Test
    fun everyTargetNeedsItsJavaAndTheLoaderAndNamesTheBrokenPacketEvents() {
        val requirements = ModRequirements.of(
            listOf(
                target("1.21.1", 21, PacketEventsSupport.BROKEN, ">=2.14.0 <=2.15.1"),
                target("26.3", 25, PacketEventsSupport.SUPPORTED, null),
                target("26.4", 25, PacketEventsSupport.BROKEN, "<=2.15.1"),
            ),
            "fabricloader",
        ) { if (it.minecraft == "26.4") "0.20.3" else "0.20.1" }

        assertEquals(
            """
            modl-plugin-requirements 1
            needs FABRIC/1.21.1 java 21
            needs FABRIC/1.21.1 fabricloader 0.20.1
            breaks FABRIC/1.21.1 packetevents 2.14.0 2.15.1
            needs FABRIC/26.3 java 25
            needs FABRIC/26.3 fabricloader 0.20.1
            needs FABRIC/26.4 java 25
            needs FABRIC/26.4 fabricloader 0.20.3
            breaks FABRIC/26.4 packetevents 0 2.15.1

            """.trimIndent(),
            PluginRequirements(requirements).write(),
        )
    }

    @Test
    fun aBrokenRangeTheFileCannotHoldFailsTheBuild() {
        val refusal = assertThrows<IllegalArgumentException> {
            ModRequirements.of(listOf(target("26.4", 25, PacketEventsSupport.BROKEN, "<2.16.0")), "fabricloader") { "0.20.1" }
        }

        assertTrue(refusal.message.orEmpty().contains("FABRIC/26.4 breaks packetevents '<2.16.0'"), refusal.message)
    }

    @Test
    fun theFileHoldsEveryLoadersRepositoryTargets() {
        ModLoader.entries.forEach { loader ->
            val targets = ModTargets.parse(loader, PLATFORMS.resolve(loader.id).resolve(ModLoader.TARGETS_FILE_NAME).readText(), SCHEMA)

            val servers = ModRequirements.of(targets, loader.id) { "1" }.map(PluginRequirement::server).distinct()

            assertEquals(targets.map { "${loader.name}/${it.minecraft}" }, servers)
        }
    }

    private fun target(minecraft: String, java: Int, support: PacketEventsSupport, breaks: String?) =
        ModTargetSpec(ModLoader.FABRIC, minecraft, java, support, breaks)

    private companion object {
        val PLATFORMS = File(System.getProperty("modl.platformsDirectory"))
        val SCHEMA: String = PLATFORMS.resolve("targets.schema.json").readText()
    }
}
