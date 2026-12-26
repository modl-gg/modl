package gg.modl.build.mods

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class AdapterFamiliesTest {
    @Test
    fun eachReleaseGetsTheFamiliesOfItsVersionRanges() {
        assertEquals(listOf("era-1-20", "pre-1-21-4", "pre-1-21-11", "pre-26", "pre-26-3", "commands-brigadier-nodes"), families("1.20.1"))
        assertEquals(listOf("era-1-21", "pre-1-21-4", "pre-1-21-11", "pre-26", "pre-26-3", "play-c2s", "commands-parse-results", "commands-brigadier-nodes"), families("1.21.1"))
        assertEquals(listOf("era-1-21", "post-1-21-4", "pre-1-21-11", "pre-26", "pre-26-3", "play-c2s", "commands-parse-results", "commands-brigadier-nodes"), families("1.21.4"))
        assertEquals(listOf("era-1-21", "post-1-21-4", "post-1-21-11", "pre-26", "pre-26-3", "play-c2s", "commands-parse-results", "commands-brigadier-nodes"), families("1.21.11"))
        assertEquals(listOf("era-1-21", "post-1-21-4", "post-1-21-11", "post-26", "pre-26-3", "commands-parse-results", "commands-brigadier-nodes"), families("26.2"))
        assertEquals(listOf("era-1-21", "post-1-21-4", "post-1-21-11", "post-26", "post-26-3", "commands-parse-results", "commands-brigadier-nodes"), families("26.3"))
        assertEquals(listOf("era-1-21", "post-1-21-4", "post-1-21-11", "post-26", "post-26-3", "commands-parse-box"), families("26.4"))
    }

    @Test
    fun releasesCompareByNumberNotText() {
        assertTrue(MinecraftRelease.of("1.21.11") > MinecraftRelease.of("1.21.4"))
        assertTrue(MinecraftRelease.of("1.21") < MinecraftRelease.of("1.21.1"))
        assertEquals(0, MinecraftRelease.of("26").compareTo(MinecraftRelease.of("26.0")))
    }

    @Test
    fun trailingZeroPartsDoNotMakeAnotherRelease() {
        assertEquals(MinecraftRelease.of("1.21"), MinecraftRelease.of("1.21.0"))
        assertEquals(MinecraftRelease.of("1.21").hashCode(), MinecraftRelease.of("1.21.0").hashCode())
        assertEquals("1.21", MinecraftRelease.of("1.21.0").toString())
        assertNotEquals(MinecraftRelease.of("1.21"), MinecraftRelease.of("1.21.1"))
    }

    @Test
    fun aVersionThatIsNotOneReleaseIsRefused() {
        listOf("", "1..2", ">=1.21", "1.x", "+1.21", "1.99999999999").forEach { version ->
            assertNull(MinecraftRelease.parse(version), version)
            val failure = assertThrows<GradleException>(version) { MinecraftRelease.of(version) }
            assertEquals("'$version' is not a Minecraft release", failure.message)
        }
    }

    @Test
    fun everyFamilyFolderInTheRepositoryIsAKnownFamily() {
        val folders = File(System.getProperty("modl.platformsDirectory")).listFiles().orEmpty()
            .mapNotNull { File(it, "families").listFiles() }
            .flatMap { it.filter(File::isDirectory).map(File::getName) }
            .toSortedSet()

        assertTrue(folders.isNotEmpty())
        assertEquals(emptySet<String>(), folders - AdapterFamilies.names.toSet())
    }

    private fun families(version: String): List<String> = AdapterFamilies.of(MinecraftRelease.of(version))
}
