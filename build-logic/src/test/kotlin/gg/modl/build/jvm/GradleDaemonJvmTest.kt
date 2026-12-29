package gg.modl.build.jvm

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class GradleDaemonJvmTest {
    @Test
    fun readsTheToolchainVersion() {
        assertEquals(25, GradleDaemonJvm.toolchainVersion("toolchainVendor=ADOPTIUM\ntoolchainVersion=25\n"))
    }

    @Test
    fun refusesAFileWithoutAToolchainVersion() {
        assertThrows<GradleException> { GradleDaemonJvm.toolchainVersion("toolchainVendor=ADOPTIUM\n") }
    }
}
