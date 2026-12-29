package gg.modl.build.requirements

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.ClassPaths
import gg.modl.build.jar.ModuleHost
import gg.modl.build.jar.TestJars
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes

class PluginHostRequirementsTest {
    @Test
    fun everyHostNeedsItsJavaAndOnlySpigotNeedsPacketEvents() {
        val expected = """
            modl-plugin-requirements 1
            needs SPIGOT java 8
            needs SPIGOT packetevents 2.15.1
            needs VELOCITY java 17
            needs BUNGEECORD java 8

        """.trimIndent()

        assertEquals(expected, PluginRequirements(PluginHostRequirements.of(PLATFORM_JAVA, MINIMUM)).write())
    }

    @Test
    fun thePluginJarDemandsThePacketEventsVersionItsCodeEnforces() {
        val stated = PluginHostRequirements.of(PLATFORM_JAVA, MINIMUM)

        assertEquals(emptyList<String>(), problems(stated, enforcing(MINIMUM)))
        assertEquals(
            listOf(
                "modl-update/requirements.txt does not state 'needs SPIGOT packetevents 2.16.0', which the jar demands",
                "modl-update/requirements.txt states 'needs SPIGOT packetevents 2.15.1', which the jar does not demand",
            ),
            problems(stated, enforcing("2.16.0")),
        )
    }

    @Test
    fun aJarWithoutTheEnforcedMinimumIsRefused() {
        val stated = PluginHostRequirements.of(PLATFORM_JAVA, MINIMUM)

        assertTrue(problems(stated, null).single().contains("missing ${PacketEventsMinimum.ENFORCING_CLASS}"))
        assertTrue(problems(stated, enforcing(null)).single().contains("has no constant MINIMUM"))
    }

    private fun problems(stated: List<PluginRequirement>, enforcing: ByteArray?): List<String> {
        val entries = mapOf(PluginRequirements.ENTRY to PluginRequirements(stated).write().toByteArray()) +
            listOfNotNull(enforcing?.let { ClassPaths.classEntry(PacketEventsMinimum.ENFORCING_CLASS) to it })
        val jar: ArchiveEntries = TestJars.archive(entries)
        return PluginRequirementsCheck.problems(jar) { PluginHostRequirements.demandedBy(it, PLATFORM_JAVA) }
    }

    private fun enforcing(minimum: String?): ByteArray {
        val writer = ClassWriter(0)
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, ClassPaths.internalName(PacketEventsMinimum.ENFORCING_CLASS), null, "java/lang/Object", null)
        writer.visitField(Opcodes.ACC_STATIC or Opcodes.ACC_FINAL, "OTHER", STRING, null, "1.0").visitEnd()
        if (minimum != null) writer.visitField(Opcodes.ACC_STATIC or Opcodes.ACC_FINAL, PacketEventsMinimum.ENFORCED_FIELD, STRING, null, minimum).visitEnd()
        writer.visitEnd()
        return writer.toByteArray()
    }

    private companion object {
        const val MINIMUM = "2.15.1"
        const val STRING = "Ljava/lang/String;"
        val PLATFORM_JAVA = mapOf(ModuleHost.BUNGEECORD to 8, ModuleHost.VELOCITY to 17, ModuleHost.SPIGOT to 8)
    }
}
