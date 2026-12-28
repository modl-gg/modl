package gg.modl.build.mods

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ModsTomlTest {
    @Test
    fun aNeoForgeModNamesItsMixinsAndTypedDependencies() {
        val parsed = ParsedModsToml.parse(toml(ModsTomlDialect.NEOFORGE, listOf("a.mixins.json", "b.mixins.json")).write(), "test")

        assertEquals("javafml", parsed.root["modLoader"])
        assertEquals(listOf("a.mixins.json", "b.mixins.json"), parsed.tables("mixins").map { it["config"] })
        val dependencies = parsed.tables("dependencies.modl")
        assertEquals(listOf("required", "optional"), dependencies.map { it["type"] })
        assertEquals("[1.21.1],[26.4]", dependencies.first()["versionRange"])
        assertTrue(dependencies.all { it["side"] == "SERVER" })
    }

    @Test
    fun aForgeModMarksDependenciesMandatoryAndShipsPackMetadata() {
        val toml = toml(ModsTomlDialect.FORGE, emptyList())
        val parsed = ParsedModsToml.parse(toml.write(), "test")

        assertEquals(listOf("true", "false"), parsed.tables("dependencies.modl").map { it["mandatory"] })
        assertTrue(toml.packMetadata().orEmpty().contains("\"pack_format\": 15"))
        assertNull(toml(ModsTomlDialect.NEOFORGE, emptyList()).packMetadata())
    }

    @Test
    fun everyReleaseLineStatesItsOwnMinimumAndOnlySuchARangeIsReadBack() {
        val minimums = listOf("21.1.268", "21.11.48", "26.4.0.34-beta")

        assertEquals("[21.1.268,21.11-alpha),[21.11.48,26.4.0-alpha),[26.4.0.34-beta,)", ModsToml.fromEachMinimum(minimums))
        assertEquals(minimums, ModsToml.minimumsOf(ModsToml.fromEachMinimum(minimums)))
        assertEquals("[26.4.0.34-beta,26.4.1-alpha),[26.4.1.7,)", ModsToml.fromEachMinimum(listOf("26.4.0.34-beta", "26.4.1.7")))
        assertThrows<IllegalArgumentException> { ModsToml.fromEachMinimum(listOf("21.4.161", "21.1.268")) }
        assertEquals(listOf("47.4.29"), ModsToml.minimumsOf("[47.4.29,)"))
        listOf("[21.1.268]", "(21.1.268,)", "[21.1,22)", "[21.1,),[26,)", ModsToml.ANY_VERSION).forEach { assertNull(ModsToml.minimumsOf(it), it) }
    }

    @Test
    fun forgeRefusesMixinsInTheModsToml() {
        assertThrows<IllegalArgumentException> { toml(ModsTomlDialect.FORGE, listOf("a.mixins.json")) }
    }

    @Test
    fun quotesAndBackslashesSurviveARoundTrip() {
        val parsed = ParsedModsToml.parse(toml(ModsTomlDialect.NEOFORGE, emptyList(), description = "say \"hi\" \\ bye").write(), "test")

        assertEquals("say \"hi\" \\ bye", parsed.tables("mods").single()["description"])
    }

    @Test
    fun aLineThatIsNeitherATableNorAValueIsRefused() {
        assertThrows<GradleException> { ParsedModsToml.parse("modLoader = javafml", "test") }
    }

    private fun toml(dialect: ModsTomlDialect, mixins: List<String>, description: String = "moderation") = ModsToml(
        dialect = dialect,
        loaderVersion = "[4,)",
        license = ModLoader.LICENSE,
        modId = "modl",
        version = "3.0.0",
        displayName = "modl",
        description = description,
        authors = "byteful",
        url = "https://example.invalid",
        mixinConfigs = mixins,
        dependencies = listOf(
            ModsTomlDependency("minecraft", required = true, versionRange = ModsToml.exactVersions(listOf("1.21.1", "26.4"))),
            ModsTomlDependency("pcf", required = false, versionRange = "*"),
        ),
    )
}
