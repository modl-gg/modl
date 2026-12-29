package gg.modl.build.locale

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LocaleParityTest {
    @Test
    fun aTranslationWithTheSameKeysAndPlaceholdersIsInParity() {
        assertEquals(emptyList<String>(), problems("greeting: Hello {player}\nfarewell: Bye\n", "greeting: Hallo {player}\nfarewell: Tschuess\n"))
    }

    @Test
    fun missingAndUnknownKeysAreReportedInPathOrder() {
        assertEquals(listOf("unknown key: menu.back", "missing key: menu.close"), problems("menu:\n  close: Close\n", "menu:\n  back: Back\n"))
    }

    @Test
    fun aLostPlaceholderIsReported() {
        assertEquals(listOf("greeting has no placeholders, but the reference has {player}"), problems("greeting: Hello {player}\n", "greeting: Hello\n"))
    }

    @Test
    fun aMisspelledPlaceholderIsReported() {
        assertEquals(listOf("greeting has the placeholders {jugador}, {server}, but the reference has {player}, {server}"),
            problems("greeting: \"{player} on {server}\"\n", "greeting: \"{server}: {jugador}\"\n"))
    }

    @Test
    fun aPlaceholderTheReferenceDoesNotHaveIsReported() {
        assertEquals(listOf("greeting has the placeholders {player}, but the reference has none"), problems("greeting: Hello\n", "greeting: Hello {player}\n"))
    }

    @Test
    fun aRepeatedPlaceholderIsAccepted() {
        assertEquals(emptyList<String>(), problems("length: \"{days} days\"\n", "length: \"{days} den, {days} dni\"\n"))
    }

    @Test
    fun theEntriesOfAListAreCompared() {
        assertEquals(listOf("help[1] has no placeholders, but the reference has {command}", "missing key: help[2]"),
            problems("help:\n  - one\n  - \"{command}\"\n  - three\n", "help:\n  - eins\n  - zwei\n"))
    }

    private fun problems(reference: String, translation: String): List<String> =
        LocaleParity.problems(LocaleKeys.leavesOf(reference), LocaleKeys.leavesOf(translation))
}
