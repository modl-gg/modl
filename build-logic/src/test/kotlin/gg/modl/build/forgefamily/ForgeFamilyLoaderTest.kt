package gg.modl.build.forgefamily

import gg.modl.build.mods.ModLoader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.Test

class ForgeFamilyLoaderTest {
    @Test
    fun `each forge-family project resolves to its own loader`() {
        assertEquals(ForgeFamilyLoader.NEOFORGE, ForgeFamilyLoader.of(ModLoader.NEOFORGE.distributionPath))
        assertEquals(ForgeFamilyLoader.FORGE, ForgeFamilyLoader.of(ModLoader.FORGE.distributionPath))
    }

    @Test
    fun `the fabric distribution is not a forge-family project`() {
        assertThrows<IllegalArgumentException> { ForgeFamilyLoader.of(ModLoader.FABRIC.distributionPath) }
    }

    @Test
    fun `no two forge-family loaders share a mod loader`() {
        assertEquals(ForgeFamilyLoader.entries.size, ForgeFamilyLoader.entries.map { it.loader }.toSet().size)
    }
}
