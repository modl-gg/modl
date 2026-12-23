package gg.modl.build.domains

import gg.modl.build.PinnedGzipFile
import gg.modl.build.sha256
import gg.modl.build.toHex
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.IDN
import java.util.zip.GZIPOutputStream

class TopLevelDomainListTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun labelsAreLowercaseSortedAndCarryTheirUnicodeForm() {
        val list = TopLevelDomainList.parse(LIST)

        assertEquals("2026122300", list.version)
        assertEquals(listOf("com", "gg", "net", "xn--3e0b707e", "xn--p1ai", "\u0440\u0444", "\ud55c\uad6d"), list.labels)
    }

    @Test
    fun renderingIsDeterministicAndIndependentOfTheSourceOrder() {
        val reordered = LIST.lines().let { listOf(it.first()) + it.drop(1).reversed() }.joinToString("\n")

        assertArrayEquals(TopLevelDomainList.parse(LIST).render(), TopLevelDomainList.parse(reordered).render())
        assertTrue(TopLevelDomainList.parse(LIST).render().toString(Charsets.UTF_8).startsWith("${TopLevelDomainList.FORMAT}\nversion 2026122300\ncom\n"))
    }

    @Test
    fun punycodeDecodesLikeTheJdk() {
        listOf("p1ai", "3e0b707e", "fiqs8s", "wgbh1c", "h2brj9c", "90ais", "mgbaam7a8h", "j6w193g").forEach { label ->
            assertEquals(IDN.toUnicode(Punycode.ACE_PREFIX + label), Punycode.decode(label), label)
        }
    }

    @Test
    fun aListWithoutTheVersionLineOrWithAMalformedLabelIsRefused() {
        assertThrows<GradleException> { TopLevelDomainList.parse("COM\nNET\n") }
        assertThrows<GradleException> { TopLevelDomainList.parse("# Version 1, Last Updated today\nCOM\nexample.com\n") }
        assertThrows<GradleException> { TopLevelDomainList.parse("# Version 1, Last Updated today\nXN--!!\n") }
        assertThrows<GradleException> { TopLevelDomainList.parse("# Version 1, Last Updated today\n") }
    }

    @Test
    fun theStoredListMustMatchItsPin() {
        val stored = directory.resolve("tlds.txt.gz")
        GZIPOutputStream(stored.outputStream()).use { it.write(LIST.toByteArray()) }
        val pin = LIST.toByteArray().inputStream().sha256().toHex()

        assertEquals(LIST, PinnedGzipFile.read(stored, pin))
        assertThrows<GradleException> { PinnedGzipFile.read(stored, "0".repeat(64)) }
        assertThrows<GradleException> { PinnedGzipFile.read(directory.resolve("missing.txt.gz"), pin) }
    }

    private companion object {
        val LIST = "# Version 2026122300, Last Updated Wed Dec 23 07:07:01 2026 UTC\nNET\nCOM\nGG\nXN--P1AI\nXN--3E0B707E\n"
    }
}
