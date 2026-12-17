package gg.modl.build

object PluginDescriptorCheck {
    private const val PACKET_EVENTS = "packetevents"
    private val SPIGOT_HARD_DEPENDENCY = Regex("(?m)^depend:")

    fun problems(jar: ArchiveEntries, hosts: Set<ModuleHost>): List<String> {
        val problems = mutableListOf<String>()
        hosts.mapNotNull(ModuleHost::descriptor).forEach { descriptor ->
            val content = jar.text(descriptor)
            if (content != null && PACKET_EVENTS !in content) problems += "$descriptor does not declare PacketEvents"
        }
        if (jar.text(ModuleHost.SPIGOT.requiredDescriptor())?.let(SPIGOT_HARD_DEPENDENCY::containsMatchIn) == true) {
            problems += "${ModuleHost.SPIGOT.requiredDescriptor()} must not hard-depend on other plugins; modl fails closed itself when PacketEvents is missing"
        }
        return problems
    }
}
