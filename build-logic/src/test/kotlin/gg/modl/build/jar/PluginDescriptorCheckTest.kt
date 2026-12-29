package gg.modl.build.jar

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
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
        assertRefused(problems("name: modl\ndepend: [packetevents]\n"), "plugin.yml must not hard-depend on other plugins [packetevents]")
    }

    @Test
    fun aHardDependencyOnAProxyIsRefused() {
        val bungee = "name: modl\nsoftDepends: [packetevents]\n"
        val velocity = """{"dependencies":[{"id":"packetevents","optional":true},{"id":"litebans","optional":%s}]}"""

        assertEquals(emptyList<String>(), problems(bungee, ModuleHost.BUNGEECORD))
        assertRefused(problems("${bungee}depends: [LiteBans]\n", ModuleHost.BUNGEECORD), "bungee.yml must not hard-depend on other plugins [LiteBans]")
        assertEquals(emptyList<String>(), problems(velocity.format(true), ModuleHost.VELOCITY))
        assertRefused(problems(velocity.format(false), ModuleHost.VELOCITY), "velocity-plugin.json must not hard-depend on other plugins [litebans]")
    }

    @Test
    fun anApiVersionOlderServersRefuseIsRefused() {
        val descriptor = "name: modl\nsoftdepend: [packetevents]\napi-version: "

        assertEquals(emptyList<String>(), problems("${descriptor}1.13\n"))
        assertRefused(problems("${descriptor}'1.21'\n"), "plugin.yml must keep api-version 1.13, not 1.21")
    }

    private fun assertRefused(problems: List<String>, fragment: String) {
        assertEquals(1, problems.size, problems.toString())
        assertTrue(problems.single().contains(fragment), problems.toString())
    }

    private fun problems(descriptor: String, host: ModuleHost = ModuleHost.SPIGOT): List<String> =
        PluginDescriptorCheck.problems(TestJars.archive(mapOf(host.requiredDescriptor() to descriptor.toByteArray())), setOf(host))
}
