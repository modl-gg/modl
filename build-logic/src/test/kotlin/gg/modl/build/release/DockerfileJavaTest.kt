package gg.modl.build.release

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DockerfileJavaTest {
    private val buildDockerfile = """
        FROM --platform=${'$'}BUILDPLATFORM node:24-bookworm AS panel
        FROM --platform=${'$'}BUILDPLATFORM eclipse-temurin:%TOOLCHAIN%-jdk AS toolchain
        FROM --platform=${'$'}BUILDPLATFORM eclipse-temurin:%GRADLE%-jdk AS server
        COPY --from=toolchain /opt/java/openjdk /opt/toolchain-jdk
        COPY --from=panel /workspace/panel/dist panel/dist
        RUN --mount=type=cache,target=/root/.gradle \
            chmod +x gradlew \
            && ./gradlew :backend:bootJar -Porg.gradle.java.installations.paths=/opt/toolchain-jdk --no-daemon
        FROM eclipse-temurin:%RUNTIME%-jre AS runtime
        ENTRYPOINT ["java", "-jar", "/app/modl-server.jar"]
        FROM scratch AS release-dist
        FROM runtime AS release
        FROM runtime AS source
    """.trimIndent()

    private fun dockerfile(toolchain: Int, gradle: Int, runtime: Int): String = buildDockerfile
        .replace("%TOOLCHAIN%", toolchain.toString())
        .replace("%GRADLE%", gradle.toString())
        .replace("%RUNTIME%", runtime.toString())

    @Test
    fun acceptsStagesThatMatchTheBuild() {
        assertEquals(emptyList<String>(), DockerfileJava.problems(dockerfile(21, 25, 21), 21, 25))
    }

    @Test
    fun namesAServerImageOfAnotherRelease() {
        val dockerfile = "FROM eclipse-temurin:21-jdk AS server\nFROM docker.io/library/eclipse-temurin:25-jre AS runtime\nCMD [\"java\"]\n"

        assertEquals(
            listOf("FROM docker.io/library/eclipse-temurin:25-jre runs the server on Java 25, but modl.serverJava is 21"),
            DockerfileJava.problems(dockerfile, 21, 25),
        )
    }

    @Test
    fun namesAGradleStageOfAnotherRelease() {
        assertEquals(
            listOf("FROM eclipse-temurin:21-jdk runs Gradle on Java 21, but toolchainVersion in gradle/gradle-daemon-jvm.properties is 25"),
            DockerfileJava.problems(dockerfile(21, 21, 21), 21, 25),
        )
    }

    @Test
    fun namesAToolchainStageOfAnotherRelease() {
        assertEquals(
            listOf("FROM eclipse-temurin:17-jdk supplies the Gradle toolchain with Java 17, but modl.serverJava is 21"),
            DockerfileJava.problems(dockerfile(17, 25, 21), 21, 25),
        )
    }

    @Test
    fun followsAStageBuiltOnTheRuntimeStage() {
        val dockerfile = "FROM amazoncorretto:17 AS runtime\nFROM runtime AS release\nENTRYPOINT [\"java\"]\n"

        assertEquals(
            listOf("FROM amazoncorretto:17 runs the server on Java 17, but modl.serverJava is 21"),
            DockerfileJava.problems(dockerfile, 21, 25),
        )
    }

    @Test
    fun readsTheJavaReleaseOfEveryKnownJavaImage() {
        mapOf(
            "eclipse-temurin:17.0.9_9-jre@sha256:abc" to 17,
            "amazoncorretto:21-al2023" to 21,
            "openjdk:21-slim" to 21,
            "sapmachine:21-jre-ubuntu" to 21,
            "ibm-semeru-runtimes:open-21-jre" to 21,
            "azul/zulu-openjdk-debian:21-jre" to 21,
            "bellsoft/liberica-openjre-debian:21" to 21,
            "mcr.microsoft.com/openjdk/jdk:21-ubuntu" to 21,
            "ghcr.io/graalvm/jdk-community:21" to 21,
            "gcr.io/distroless/java21-debian12:nonroot" to 21,
            "gcr.io/distroless/java17" to 17,
        ).forEach { (image, java) -> assertEquals(java, DockerfileJava.javaReleaseOf(image), image) }
    }

    @Test
    fun refusesAServerImageWhoseJavaReleaseIsUnknown() {
        val problems = DockerfileJava.problems("FROM ubuntu:24.04 AS runtime\nENTRYPOINT [\"java\"]\n", 21, 25)

        assertEquals(1, problems.size)
        assertTrue(problems.single().contains("runs the server on a Java release that cannot be read from the image name"), problems.single())
    }

    @Test
    fun refusesADockerfileWithoutAStageThatRunsTheServer() {
        val problems = DockerfileJava.problems("FROM eclipse-temurin:21-jre\n", 21, 25)

        assertEquals(1, problems.size)
        assertTrue(problems.single().contains("no stage has an ENTRYPOINT or CMD"), problems.single())
    }
}
