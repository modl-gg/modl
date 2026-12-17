package gg.modl.build.fabric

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

data class FabricTargetSpec(
    val minecraft: String,
    val java: Int,
    val packetEvents: PacketEventsSupport,
    val packetEventsBreaks: String?,
) {
    val projectName: String
        get() = FabricModLayout.ADAPTER_PROJECT_PREFIX + minecraft.replace('.', '_')

    val adapterId: String
        get() = FabricModLayout.adapterId(projectName)

    val catalogKey: String
        get() = minecraft.replace('.', '-')

    val release: List<Int>
        get() = minecraft.split('.').map(String::toInt)
}

object FabricTargets {
    const val FILE = "minecraft/platforms/fabric/targets.json"
    const val SCHEMA_FILE = "minecraft/platforms/fabric/targets.schema.json"

    fun read(providers: ProviderFactory, root: Directory): List<FabricTargetSpec> =
        parse(providers.fileContents(root.file(FILE)).asText.get(), providers.fileContents(root.file(SCHEMA_FILE)).asText.get())

    fun parse(text: String, schemaText: String): List<FabricTargetSpec> {
        val document = JsonSlurper().parseText(text)
        val problems = JsonSchemaSubset.parse(schemaText, SCHEMA_FILE).problems(document)
        if (problems.isNotEmpty()) throw GradleException("$FILE does not match $SCHEMA_FILE:\n" + problems.joinToString("\n") { "  $it" })
        val targets = ((document as Map<*, *>)["targets"] as List<*>).map { target(it as Map<*, *>) }
        val duplicates = targets.groupBy { it.minecraft }.filterValues { it.size > 1 }.keys
        if (duplicates.isNotEmpty()) throw invalid("lists Minecraft ${duplicates.sorted()} more than once")
        if (targets.sortedWith(RELEASE_ORDER) != targets) throw invalid("must list the targets from the oldest to the newest Minecraft release")
        return targets
    }

    private fun target(entry: Map<*, *>): FabricTargetSpec {
        val minecraft = entry["minecraft"] as String
        val packetEvents = entry["packetEvents"] as Map<*, *>
        val support = PacketEventsSupport.of(packetEvents["support"] as String, "$FILE target $minecraft")
        return FabricTargetSpec(minecraft, (entry["java"] as Number).toInt(), support, packetEvents["breaks"] as String?)
    }

    private val RELEASE_ORDER: Comparator<FabricTargetSpec> = Comparator { first, second ->
        val left = first.release
        val right = second.release
        (0 until maxOf(left.size, right.size)).asSequence()
            .map { index -> left.getOrElse(index) { 0 }.compareTo(right.getOrElse(index) { 0 }) }
            .firstOrNull { it != 0 } ?: 0
    }

    private fun invalid(problem: String): GradleException = GradleException("$FILE $problem")
}
