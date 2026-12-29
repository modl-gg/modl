package gg.modl.build.requirements

import gg.modl.build.jar.ArchiveEntries

object PluginRequirementsCheck {
    fun problems(jar: ArchiveEntries, demandedBy: (ArchiveEntries) -> List<PluginRequirement>): List<String> {
        val entry = PluginRequirements.ENTRY
        val text = jar.text(entry) ?: return listOf("missing $entry")
        val stated = runCatching { PluginRequirements.parse(text).requirements }.getOrElse { return listOf("$entry: ${it.message}") }
        val demanded = runCatching { demandedBy(jar).distinct() }.getOrElse { return listOf("$entry cannot state what the jar demands: ${it.message}") }
        return (demanded - stated.toSet()).map { "$entry does not state '${it.line}', which the jar demands" } +
            (stated - demanded.toSet()).map { "$entry states '${it.line}', which the jar does not demand" }
    }
}
