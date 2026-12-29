package gg.modl.build.mods

import gg.modl.build.jar.TestJars
import gg.modl.build.forgefamily.ForgeFamilyLoader
import gg.modl.build.requirements.PluginRequirement
import gg.modl.build.requirements.PluginRequirementsCheck
import gg.modl.build.requirements.PluginRequirements
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ForgeFamilyRequirementsTest {
    @Test
    fun aNeoForgeModDemandsItsJavaAndTheLoaderBuildOfEachMinecraftVersion() {
        val stated = needs("NEOFORGE/1.21.1", 21, "neoforge", "21.1.268") + needs("NEOFORGE/26.4", 25, "neoforge", "26.4.0.34-beta")

        assertEquals(emptyList<String>(), problems(ForgeFamilyLoader.NEOFORGE, NEOFORGE_ADAPTERS, stated, NEOFORGE_RANGE))
    }

    @Test
    fun aForgeModDemandsTheVersionTheLoaderReports() {
        val minimum = ForgeFamilyLoader.FORGE.mod.loaderMinimum("1.20.1-47.4.29")

        assertEquals("47.4.29", minimum)
        assertEquals(emptyList<String>(), problems(ForgeFamilyLoader.FORGE, FORGE_ADAPTERS, needs("FORGE/1.20.1", 17, "forge", minimum), ModsToml.fromEachMinimum(listOf(minimum))))
    }

    @Test
    fun aMinecraftVersionTheFileLeavesOutIsRefused() {
        val problems = problems(ForgeFamilyLoader.NEOFORGE, NEOFORGE_ADAPTERS, needs("NEOFORGE/1.21.1", 21, "neoforge", "21.1.268"), NEOFORGE_RANGE)

        assertContains(problems, "does not state 'needs NEOFORGE/26.4 java 25'")
        assertContains(problems, "does not state 'needs NEOFORGE/26.4 neoforge 26.4.0.34-beta'")
    }

    @Test
    fun anotherLoaderMinimumThanTheDescriptorsIsRefused() {
        val problems = problems(ForgeFamilyLoader.FORGE, FORGE_ADAPTERS, needs("FORGE/1.20.1", 17, "forge", "47.4.0"), "[47.4.29,)")

        assertContains(problems, "does not state 'needs FORGE/1.20.1 forge 47.4.29'")
        assertContains(problems, "states 'needs FORGE/1.20.1 forge 47.4.0'")
    }

    @Test
    fun aLoaderRangeTheFileCannotHoldIsRefused() {
        val stated = needs("FORGE/1.20.1", 17, "forge", "47.4.29")

        assertContains(problems(ForgeFamilyLoader.FORGE, FORGE_ADAPTERS, stated, "[47.4.29,48)"), "must depend once on forge from one version on for each of the 1 Minecraft versions, not on [47.4.29,48)")
    }

    @Test
    fun oneLoaderMinimumForSeveralMinecraftVersionsIsRefused() {
        val stated = needs("NEOFORGE/1.21.1", 21, "neoforge", "21.1.268") + needs("NEOFORGE/26.4", 25, "neoforge", "21.1.268")

        assertContains(problems(ForgeFamilyLoader.NEOFORGE, NEOFORGE_ADAPTERS, stated, "[21.1.268,)"), "for each of the 2 Minecraft versions, not on [21.1.268,)")
    }

    @Test
    fun aRequiredModOrAnOptionalModWithAVersionIsRefused() {
        ForgeFamilyLoader.entries.forEach { family ->
            val adapters = if (family == ForgeFamilyLoader.FORGE) FORGE_ADAPTERS else NEOFORGE_ADAPTERS
            val minimums = adapters.indices.map { "${it + 1}.0.0" }
            val range = ModsToml.fromEachMinimum(minimums)
            val stated = adapters.zip(minimums).flatMap { (adapter, minimum) -> needs(family.loader.serverName(adapter.minecraft), adapter.java, family.mod.loaderMod, minimum) }

            assertContains(problems(family, adapters, stated, range, ModsTomlDependency("geckolib", required = true, versionRange = "*")), "depends on [geckolib *]")
            assertContains(problems(family, adapters, stated, range, ModsTomlDependency("voicechat", required = false, versionRange = "[2.6,)")),
                "depends on [voicechat [2.6,)]")
            assertEquals(emptyList<String>(), problems(family, adapters, stated, range, ModsTomlDependency("voicechat", required = false, versionRange = "*")))
        }
    }

    private fun problems(
        family: ForgeFamilyLoader,
        adapters: List<ModAdapter>,
        stated: List<PluginRequirement>,
        loaderRange: String,
        vararg others: ModsTomlDependency,
    ): List<String> {
        val mod = family.mod
        val toml = ModsToml(
            dialect = mod.dialect,
            loaderVersion = "[1,)",
            license = ModLoader.LICENSE,
            modId = MOD_ID,
            version = "3.0.0",
            displayName = "modl",
            description = "moderation",
            authors = "byteful",
            url = "https://example.invalid",
            mixinConfigs = emptyList(),
            dependencies = listOf(
                ModsTomlDependency(mod.loaderMod, required = true, versionRange = loaderRange),
                ModsTomlDependency(mod.minecraftMod, required = true, versionRange = ModsToml.exactVersions(adapters.map(ModAdapter::minecraft))),
            ) + others,
        )
        val jar = TestJars.archive(mapOf(
            mod.metadataPath to toml.write().toByteArray(),
            PluginRequirements.ENTRY to PluginRequirements(stated).write().toByteArray(),
        ))
        return PluginRequirementsCheck.problems(jar) { ForgeFamilyRequirements.demandedBy(it, family.loader, mod, MOD_ID, adapters) }
    }

    private fun needs(server: String, java: Int, loader: String, minimum: String): List<PluginRequirement> =
        listOf(PluginRequirement.Needs(server, "java", java.toString()), PluginRequirement.Needs(server, loader, minimum))

    private fun assertContains(problems: List<String>, fragment: String) {
        assertTrue(problems.any { fragment in it }, "expected a problem containing '$fragment' in $problems")
    }

    private companion object {
        const val MOD_ID = "modl"
        const val NEOFORGE_RANGE = "[21.1.268,26.4.0-alpha),[26.4.0.34-beta,)"
        val NEOFORGE_ADAPTERS = listOf(ModAdapter("v1_21_1", "1.21.1", 21), ModAdapter("v26_4", "26.4", 25))
        val FORGE_ADAPTERS = listOf(ModAdapter("v1_20_1", "1.20.1", 17))
    }
}
