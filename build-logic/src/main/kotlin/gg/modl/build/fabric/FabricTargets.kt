package gg.modl.build.fabric

import groovy.json.JsonSlurper
import org.gradle.api.GradleException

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

    private val EXACT_RELEASE = Regex("[0-9]+(\\.[0-9]+)+")

    fun parse(text: String): List<FabricTargetSpec> {
        val root = JsonSlurper().parseText(text) as? Map<*, *> ?: throw invalid("is not a JSON object")
        val entries = root["targets"] as? List<*> ?: throw invalid("has no targets list")
        val targets = entries.mapIndexed { index, entry -> target(entry as? Map<*, *> ?: throw invalid("target $index is not an object")) }
        if (targets.isEmpty()) throw invalid("lists no targets")
        val duplicates = targets.groupBy { it.minecraft }.filterValues { it.size > 1 }.keys
        if (duplicates.isNotEmpty()) throw invalid("lists Minecraft ${duplicates.sorted()} more than once")
        if (targets.sortedWith(RELEASE_ORDER) != targets) throw invalid("must list the targets from the oldest to the newest Minecraft release")
        return targets
    }

    private fun target(entry: Map<*, *>): FabricTargetSpec {
        val minecraft = entry["minecraft"] as? String ?: throw invalid("has a target without a minecraft version")
        if (!EXACT_RELEASE.matches(minecraft)) throw invalid("target $minecraft is not one exact Minecraft release")
        val java = entry["java"] as? Int ?: throw invalid("target $minecraft has no java release")
        val packetEvents = entry["packetEvents"] as? Map<*, *> ?: throw invalid("target $minecraft has no packetEvents object")
        val support = PacketEventsSupport.of(packetEvents["support"] as? String ?: "", "$FILE target $minecraft")
        val breaks = packetEvents["breaks"] as? String
        if ((support == PacketEventsSupport.BROKEN) != (breaks != null)) {
            throw invalid("target $minecraft must name the PacketEvents versions it breaks exactly when its support is broken")
        }
        if (support != PacketEventsSupport.SUPPORTED && (packetEvents["reason"] as? String).isNullOrBlank()) {
            throw invalid("target $minecraft must give the reason PacketEvents is not supported")
        }
        return FabricTargetSpec(minecraft, java, support, breaks)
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
