package gg.modl.build.requirements

import gg.modl.build.jar.ArchiveEntries
import gg.modl.build.jar.ModuleHost

object PluginHostRequirements {
    private val PACKET_EVENTS_REQUIRED_ON = setOf(ModuleHost.SPIGOT)

    fun of(platformJava: Map<ModuleHost, Int>, packetEventsMinimum: String): List<PluginRequirement> =
        platformJava.toSortedMap().flatMap { (host, java) ->
            listOfNotNull(
                PluginRequirement.Needs(host.name, PluginRequirements.JAVA, java.toString()),
                PluginRequirement.Needs(host.name, PluginRequirements.PACKET_EVENTS, packetEventsMinimum).takeIf { host in PACKET_EVENTS_REQUIRED_ON },
            )
        }

    fun demandedBy(jar: ArchiveEntries, platformJava: Map<ModuleHost, Int>): List<PluginRequirement> =
        of(platformJava, PacketEventsMinimum.enforcedBy(jar))
}
