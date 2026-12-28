package gg.modl.build.mods

import gg.modl.build.requirements.PluginRequirement
import gg.modl.build.requirements.PluginRequirements

object ModRequirements {
    fun of(targets: List<ModTargetSpec>, loaderMod: String, loaderMinimum: (ModTargetSpec) -> String): List<PluginRequirement> = targets.flatMap { target ->
        val server = target.loader.serverName(target.minecraft)
        onServer(server, target.java, loaderMod, loaderMinimum(target)) +
            listOfNotNull(target.packetEventsBreaks?.let { PluginRequirement.Breaks.of(server, PluginRequirements.PACKET_EVENTS, it) })
    }

    fun onServer(server: String, java: Int, loaderMod: String, loaderMinimum: String): List<PluginRequirement> = listOf(
        PluginRequirement.Needs(server, PluginRequirements.JAVA, java.toString()),
        PluginRequirement.Needs(server, loaderMod, loaderMinimum),
    )
}
