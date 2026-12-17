package gg.modl.build.mods

import gg.modl.build.JsonSchemaSubset
import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.gradle.api.file.Directory
import org.gradle.api.provider.ProviderFactory

enum class PacketEventsSupport(val key: String) {
    SUPPORTED("supported"),
    UNAVAILABLE("unavailable"),
    BROKEN("broken");

    companion object {
        fun of(key: String, source: String): PacketEventsSupport =
            entries.firstOrNull { it.key == key }
                ?: throw GradleException("$source: PacketEvents support '$key' is not one of ${entries.map { it.key }}")
    }
}

enum class ProxyForwardingSupport(val key: String) {
    SUPPORTED("supported"),
    UNAVAILABLE("unavailable");

    companion object {
        fun of(key: String, source: String): ProxyForwardingSupport =
            entries.firstOrNull { it.key == key }
                ?: throw GradleException("$source: proxy forwarding support '$key' is not one of ${entries.map { it.key }}")
    }
}

data class ModTargetSpec(
    val loader: ModLoader,
    val minecraft: String,
    val java: Int,
    val packetEvents: PacketEventsSupport,
    val packetEventsBreaks: String?,
    val proxyForwarding: ProxyForwardingSupport,
) {
    val projectName: String
        get() = ModLoader.ADAPTER_PROJECT_PREFIX + minecraft.replace('.', '_')

    val projectPath: String
        get() = loader.modulePath(projectName)

    val catalogKey: String
        get() = minecraft.replace('.', '-')

    val release: List<Int>
        get() = minecraft.split('.').map(String::toInt)
}

object ModTargets {
    fun read(providers: ProviderFactory, root: Directory, loader: ModLoader): List<ModTargetSpec> =
        parse(loader, providers.fileContents(root.file(loader.targetsFile)).asText.get(),
            providers.fileContents(root.file(ModLoader.SCHEMA_FILE)).asText.get())

    fun parse(loader: ModLoader, text: String, schemaText: String): List<ModTargetSpec> {
        val source = loader.targetsFile
        val document = JsonSlurper().parseText(text)
        val problems = JsonSchemaSubset.parse(schemaText, ModLoader.SCHEMA_FILE).problems(document)
        if (problems.isNotEmpty()) throw GradleException("$source does not match ${ModLoader.SCHEMA_FILE}:\n" + problems.joinToString("\n") { "  $it" })
        val targets = ((document as Map<*, *>)["targets"] as List<*>).map { target(loader, it as Map<*, *>) }
        val duplicates = targets.groupBy { it.minecraft }.filterValues { it.size > 1 }.keys
        if (duplicates.isNotEmpty()) throw GradleException("$source lists Minecraft ${duplicates.sorted()} more than once")
        if (targets.sortedWith(RELEASE_ORDER) != targets) throw GradleException("$source must list the targets from the oldest to the newest Minecraft release")
        return targets
    }

    private fun target(loader: ModLoader, entry: Map<*, *>): ModTargetSpec {
        val minecraft = entry["minecraft"] as String
        val source = "${loader.targetsFile} target $minecraft"
        val packetEvents = entry["packetEvents"] as Map<*, *>
        val forwarding = entry["proxyForwarding"] as Map<*, *>
        return ModTargetSpec(
            loader = loader,
            minecraft = minecraft,
            java = (entry["java"] as Number).toInt(),
            packetEvents = PacketEventsSupport.of(packetEvents["support"] as String, source),
            packetEventsBreaks = packetEvents["breaks"] as String?,
            proxyForwarding = ProxyForwardingSupport.of(forwarding["support"] as String, source),
        )
    }

    private val RELEASE_ORDER: Comparator<ModTargetSpec> = Comparator { first, second ->
        val left = first.release
        val right = second.release
        (0 until maxOf(left.size, right.size)).asSequence()
            .map { index -> left.getOrElse(index) { 0 }.compareTo(right.getOrElse(index) { 0 }) }
            .firstOrNull { it != 0 } ?: 0
    }
}
