package gg.modl.build.forgefamily

import gg.modl.build.forge.ForgeDistribution
import gg.modl.build.mods.ForgeFamilyJarCheck
import gg.modl.build.mods.ForgeFamilyMod
import gg.modl.build.mods.ModLoader
import gg.modl.build.neoforge.NeoForgeDistribution

enum class ForgeFamilyLoader(val loader: ModLoader, val mod: ForgeFamilyMod, val jarCheck: ForgeFamilyJarCheck) {
    NEOFORGE(ModLoader.NEOFORGE, NeoForgeDistribution, NeoForgeDistribution),
    FORGE(ModLoader.FORGE, ForgeDistribution, ForgeDistribution);

    companion object {
        fun of(project: String): ForgeFamilyLoader {
            val loader = ModLoader.of(project)
            return entries.firstOrNull { it.loader == loader }
                ?: throw IllegalArgumentException("$project is a ${loader.displayName} project, not a Forge-family mod project")
        }
    }
}
