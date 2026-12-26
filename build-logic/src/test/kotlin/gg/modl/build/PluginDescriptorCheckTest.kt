package gg.modl.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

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
        val jar = TestJars.archive(mapOf(ModuleHost.SPIGOT.requiredDescriptor() to descriptor.toByteArray()))
        return PluginDescriptorCheck.problems(jar, setOf(ModuleHost.SPIGOT))
    }
}
