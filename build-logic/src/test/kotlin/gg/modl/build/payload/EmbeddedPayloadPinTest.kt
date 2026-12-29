package gg.modl.build.payload

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class EmbeddedPayloadPinTest {
    private val pin = EmbeddedPayloadPin("3.0.0", "5".repeat(64), 12_345_678)

    @Test
    fun writesTheFormatThePluginReads() {
        assertEquals(File(System.getProperty(FIXTURE_PROPERTY)).readText(), pin.write())
    }

    @Test
    fun roundTripsThroughItsTextForm() {
        assertEquals(pin, EmbeddedPayloadPin.parse(pin.write()))
    }

    @Test
    fun namesTheReleaseArchiveOfItsVersion() {
        assertEquals("modl-embedded-3.0.0.zip", pin.fileName)
    }

    @Test
    fun followsTheSharedReleaseVersionFixture() {
        val expectations = File(System.getProperty(RELEASE_VERSIONS_PROPERTY)).readLines().filter(String::isNotBlank)
        assertTrue(expectations.isNotEmpty())
        expectations.forEach { line ->
            val (expectation, version) = line.split(" ", limit = 2)
            when (expectation) {
                ACCEPT -> assertEquals(version, EmbeddedPayloadPin(version, "5".repeat(64), 1).version, line)
                REFUSE -> assertThrows<IllegalArgumentException>(line) { EmbeddedPayloadPin(version, "5".repeat(64), 1) }
                else -> throw AssertionError("Malformed fixture line: $line")
            }
        }
    }

    @Test
    fun refusesAMalformedPin() {
        assertThrows<IllegalArgumentException> { EmbeddedPayloadPin.parse(pin.write().replace("sha256 ", "sha ")) }
        assertThrows<IllegalArgumentException> { EmbeddedPayloadPin.parse(pin.write().replace("size 12345678", "size big")) }
        assertThrows<IllegalArgumentException> { EmbeddedPayloadPin("3.0.0", "5".repeat(63), 1) }
        assertThrows<IllegalArgumentException> { EmbeddedPayloadPin("3.0.0", "5".repeat(64), 512L * 1024 * 1024 + 1) }
    }

    private companion object {
        const val FIXTURE_PROPERTY = "modl.embeddedPayloadPinFixture"
        const val RELEASE_VERSIONS_PROPERTY = "modl.releaseVersionsFixture"
        const val ACCEPT = "accept"
        const val REFUSE = "refuse"
    }
}
