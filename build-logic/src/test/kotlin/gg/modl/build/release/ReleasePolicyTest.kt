package gg.modl.build.release

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ReleasePolicyTest {
    @Test
    fun readsTheRequiredKeys() {
        val policy = ReleasePolicy.parse("critical=false\nminUpgradeFrom=3.0.0-rc.1\n", SOURCE)

        assertEquals(ReleasePolicy(critical = false, minUpgradeFrom = "3.0.0-rc.1"), policy)
        assertEquals(listOf("--critical", "false", "--min-upgrade-from", "3.0.0-rc.1"), policy.toolArguments())
    }

    @Test
    fun passesTheVersionFloorsOnlyWhenSet() {
        val policy = ReleasePolicy.parse("critical=true\nminUpgradeFrom=3.0.0\nrequires.host=3.0.1\nrequires.launcher=3.0.2\n", SOURCE)

        assertEquals(
            listOf("--critical", "true", "--min-upgrade-from", "3.0.0", "--requires-host", "3.0.1", "--requires-launcher", "3.0.2"),
            policy.toolArguments(),
        )
    }

    @Test
    fun passesTheRevokedKeysOfARecoveryRelease() {
        val policy = ReleasePolicy.parse("critical=true\nminUpgradeFrom=3.0.0\nrevokedKeys=94731ab187c48467, 0123456789abcdef\n", SOURCE)

        assertEquals(listOf("94731ab187c48467", "0123456789abcdef"), policy.revokedKeys)
        assertEquals(
            listOf("--critical", "true", "--min-upgrade-from", "3.0.0", "--revoke-keys", "94731ab187c48467,0123456789abcdef"),
            policy.toolArguments(),
        )
    }

    @Test
    fun refusesAnIncompletePolicy() {
        assertRefused("minUpgradeFrom=3.0.0\n", "critical is missing")
        assertRefused("critical=false\n", "minUpgradeFrom is missing")
    }

    @Test
    fun refusesUnknownDuplicateAndEmptyKeys() {
        assertRefused("critical=false\nminUpgradeFrom=3.0.0\nchannel=stable\n", "unknown key channel")
        assertRefused("critical=false\ncritical=true\nminUpgradeFrom=3.0.0\n", "critical is set twice")
        assertRefused("critical=false\nminUpgradeFrom=3.0.0\nrequires.host=\n", "requires.host is empty")
        assertRefused("critical=false\nminUpgradeFrom 3.0.0\n", "is not key=value")
    }

    @Test
    fun refusesInvalidValues() {
        assertRefused("critical=yes\nminUpgradeFrom=3.0.0\n", "critical must be true or false")
        assertRefused("critical=false\nminUpgradeFrom=3.0\n", "minUpgradeFrom 3.0 is not")
        assertRefused("critical=false\nminUpgradeFrom=3.0.0\nrequires.launcher=v3.0.0\n", "requires.launcher v3.0.0 is not")
        assertRefused("critical=false\nminUpgradeFrom=3.0.0\nrevokedKeys=94731AB187C48467\n", "revokedKeys 94731AB187C48467 is not a key id")
    }

    @Test
    fun namesThePolicyFileOfAVersion() {
        assertEquals("3.0.0-rc.2.properties", ReleasePolicy.fileName("3.0.0-rc.2"))
    }

    private fun assertRefused(text: String, expected: String) {
        val failure = assertThrows<IllegalArgumentException> { ReleasePolicy.parse(text, SOURCE) }
        assertTrue(failure.message.orEmpty().startsWith("$SOURCE: "), failure.message)
        assertTrue(failure.message.orEmpty().contains(expected), failure.message)
    }

    private companion object {
        const val SOURCE = "releases/3.0.1.properties"
    }
}
