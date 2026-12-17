package gg.modl.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginDescriptorCheckTest {
    @Test
    fun descriptorsThatSoftDependOnPacketEventsPass() {
        assertEquals(emptyList<String>(), problems("name: modl\nsoftdepend: [packetevents]\n"))
    }

    @Test
    fun aDescriptorWithoutPacketEventsIsRefused() {
        assertEquals(listOf("plugin.yml does not declare PacketEvents"), problems("name: modl\n"))
    }

    @Test
    fun aSpigotHardDependencyIsRefused() {
        assertEquals(1, problems("name: modl\ndepend: [packetevents]\n").size)
    }

    private fun problems(descriptor: String): List<String> {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry(ModuleHost.SPIGOT.requiredDescriptor()))
            zip.write(descriptor.toByteArray())
            zip.closeEntry()
        }
        return PluginDescriptorCheck.problems(ArchiveEntries.read("modl.jar", bytes.toByteArray()), setOf(ModuleHost.SPIGOT))
    }
}
