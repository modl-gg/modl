package gg.modl.build.release

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class VerifyDockerJavaTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun writesAReportWhenTheImagesMatch() {
        val task = verifyTask("FROM eclipse-temurin:25-jdk AS server\nRUN ./gradlew bootJar\nFROM eclipse-temurin:21-jre\nENTRYPOINT [\"java\"]\n")

        task.verify()

        assertEquals("Dockerfile runs the server on Java 21 and Gradle on Java 25\n", directory.resolve("report.txt").readText())
    }

    @Test
    fun failsWhenAnImageRunsAnotherRelease() {
        val task = verifyTask("FROM eclipse-temurin:25-jre\nENTRYPOINT [\"java\"]\n")

        val failure = assertThrows<GradleException> { task.verify() }

        assertTrue(failure.message.orEmpty().contains("FROM eclipse-temurin:25-jre runs the server on Java 25"), failure.message)
    }

    private fun verifyTask(dockerfile: String): VerifyDockerJava {
        directory.resolve("Dockerfile").writeText(dockerfile)
        val project = ProjectBuilder.builder().withProjectDir(directory).build()
        val task = project.tasks.register("verifyDockerJava", VerifyDockerJava::class.java).get()
        task.dockerfile.set(directory.resolve("Dockerfile"))
        task.serverJava.set(21)
        task.gradleJava.set(25)
        task.report.set(directory.resolve("report.txt"))
        return task
    }
}
