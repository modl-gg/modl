package gg.modl.build.jar

import org.yaml.snakeyaml.Yaml

object PluginDescriptorCheck {
    private const val PACKET_EVENTS = "packetevents"
    private const val API_VERSION = "api-version"
    private const val OLDEST_API_VERSION = "1.13"

    fun problems(jar: ArchiveEntries, hosts: Set<ModuleHost>): List<String> {
        val problems = mutableListOf<String>()
        hosts.sorted().forEach { host ->
            val descriptor = host.descriptor ?: return@forEach
            val content = jar.text(descriptor) ?: return@forEach
            if (PACKET_EVENTS !in content) problems += "$descriptor does not declare PacketEvents"
            val required = hardDependencies(host, jar, content)
            if (required.isNotEmpty()) {
                problems += "$descriptor must not hard-depend on other plugins $required; the server would refuse modl itself, " +
                    "while modl names a missing plugin and fails closed on its own"
            }
        }
        apiVersion(jar)?.takeIf { ModuleHost.SPIGOT in hosts && it != OLDEST_API_VERSION }?.let {
            problems += "${ModuleHost.SPIGOT.requiredDescriptor()} must keep $API_VERSION $OLDEST_API_VERSION, not $it, which every older server refuses"
        }
        return problems
    }

    private fun hardDependencies(host: ModuleHost, jar: ArchiveEntries, content: String): List<Any?> = when (host) {
        ModuleHost.SPIGOT -> yaml(content)["depend"].asList()
        ModuleHost.BUNGEECORD -> yaml(content)["depends"].asList()
        ModuleHost.VELOCITY -> jar.json(host.requiredDescriptor())?.get("dependencies").asList()
            .filterIsInstance<Map<*, *>>().filter { it["optional"] != true }.map { it["id"] }
        else -> emptyList()
    }

    private fun apiVersion(jar: ArchiveEntries): String? =
        jar.text(ModuleHost.SPIGOT.requiredDescriptor())?.let { yaml(it)[API_VERSION]?.toString() }

    private fun yaml(content: String): Map<*, *> = Yaml().load<Any?>(content) as? Map<*, *> ?: emptyMap<Any, Any>()

    private fun Any?.asList(): List<*> = when (this) {
        null -> emptyList<Any>()
        is List<*> -> this
        else -> listOf(this)
    }
}
