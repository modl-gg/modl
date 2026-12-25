package gg.modl.build.sql

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class DockerCliTest {
    @Test
    fun theOutputTheErrorsAndTheExitValueAreKeptApart() {
        assertEquals(DockerResult(3, "out", "err"), DockerCli("sh").run(listOf("-c", "echo out; echo err >&2; exit 3")))
    }

    @Test
    fun aMissingDockerIsNamed() {
        val failure = assertThrows<GradleException> { DockerCli("modl-no-such-docker").run(listOf("ps")) }

        assertTrue(failure.message!!.contains("need Docker"))
    }

    @Test
    fun aCancelledBuildStopsWaiting() {
        Thread.currentThread().interrupt()

        assertThrows<GradleException> { DockerCli("sleep").run(listOf("60")) }

        assertTrue(Thread.interrupted())
    }
}
