package gg.modl.build.release

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DockerfileJavaTest {
    @Test
    fun acceptsJavaImagesOfTheServerRelease() {
        val dockerfile = """
            FROM --platform=${'$'}BUILDPLATFORM node:24-bookworm AS panel
            FROM --platform=${'$'}BUILDPLATFORM eclipse-temurin:21-jdk AS server
            FROM eclipse-temurin:21-jre AS runtime
            FROM runtime AS release
        """.trimIndent()

        assertEquals(emptyList<String>(), DockerfileJava.problems(dockerfile, 21))
    }

    @Test
    fun namesEveryJavaImageOfAnotherRelease() {
        val dockerfile = "FROM eclipse-temurin:21-jdk AS server\nfrom docker.io/library/eclipse-temurin:25-jre\n"

        assertEquals(
            listOf(
                "FROM eclipse-temurin:21-jdk runs Java 21, but modl.serverJava is 25",
            ),
            DockerfileJava.problems(dockerfile, 25),
        )
    }

    @Test
    fun readsTheJavaReleaseOfAPinnedImage() {
        assertEquals(
            listOf("FROM eclipse-temurin:17.0.9_9-jre@sha256:abc runs Java 17, but modl.serverJava is 21"),
            DockerfileJava.problems("FROM eclipse-temurin:17.0.9_9-jre@sha256:abc\n", 21),
        )
    }

    @Test
    fun refusesADockerfileWithoutAJavaImage() {
        val problems = DockerfileJava.problems("FROM node:24\n", 21)

        assertEquals(1, problems.size)
        assertTrue(problems.single().contains("no FROM line names an eclipse-temurin image"))
    }
}
