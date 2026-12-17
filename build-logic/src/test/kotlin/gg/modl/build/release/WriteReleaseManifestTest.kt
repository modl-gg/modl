package gg.modl.build.release

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class WriteReleaseManifestTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun passesTheReleaseInputsToTheManifestWriter() {
        val task = manifestTask()

        assertEquals(WriteReleaseManifest.MAIN_CLASS, task.mainClass.get())
        assertEquals(
            listOf(
                "--version", "3.0.1",
                "--artifacts", directory.resolve("dist").absolutePath,
                "--min-java", "21",
                "--commit", COMMIT,
                "--published-at", "2026-12-01T12:00:00Z",
                "--image-repository", "ghcr.io/modl-gg/modl",
                "--image-digest", DIGEST,
                "--critical", "false",
                "--min-upgrade-from", "3.0.0",
                "--output", directory.resolve("build/release/manifest.json").absolutePath,
            ),
            task.arguments(),
        )
    }

    @Test
    fun namesTheGradlePropertyOfAMissingInput() {
        val task = manifestTask()
        task.imageDigest.set(null as String?)

        val failure = assertThrows<GradleException> { task.arguments() }

        assertTrue(failure.message.orEmpty().contains("-P${ReleaseProperties.IMAGE_DIGEST}"), failure.message)
    }

    @Test
    fun passesOnlyTheGivenEnvelopeChecks() {
        val project = ProjectBuilder.builder().withProjectDir(directory).build()
        val task = project.tasks.register("verifyReleaseEnvelope", VerifyReleaseEnvelope::class.java).get()
        task.releaseVersion.set("3.0.1")
        task.envelope.set(directory.resolve("modl-release.json"))
        task.keys.set(directory.resolve("keys.txt"))
        task.payload.set(directory.resolve("manifest.json"))
        task.artifacts.set(directory.resolve("dist"))

        assertEquals(
            listOf(
                "--version", "3.0.1",
                "--envelope", directory.resolve("modl-release.json").absolutePath,
                "--keys", directory.resolve("keys.txt").absolutePath,
                "--payload", directory.resolve("manifest.json").absolutePath,
                "--artifacts", directory.resolve("dist").absolutePath,
            ),
            task.arguments(),
        )

        task.imageJars.set(directory.resolve("image"))
        task.imageDigest.set(DIGEST)
        assertEquals(
            listOf("--image-jars", directory.resolve("image").absolutePath, "--image-digest", DIGEST),
            task.arguments().takeLast(4),
        )
    }

    @Test
    fun passesTheManifestAndItsSignaturesToTheEnvelopeWriter() {
        val project = ProjectBuilder.builder().withProjectDir(directory).build()
        val task = project.tasks.register("releaseEnvelope", WriteReleaseEnvelope::class.java).get()
        task.payload.set(directory.resolve("manifest.json"))
        task.signatures.set(directory.resolve("signatures.txt"))
        task.keys.set(directory.resolve("keys.txt"))
        task.envelope.set(directory.resolve("modl-release.json"))

        assertEquals(WriteReleaseEnvelope.MAIN_CLASS, task.mainClass.get())
        assertEquals(
            listOf(
                "--payload", directory.resolve("manifest.json").absolutePath,
                "--signatures", directory.resolve("signatures.txt").absolutePath,
                "--keys", directory.resolve("keys.txt").absolutePath,
                "--output", directory.resolve("modl-release.json").absolutePath,
            ),
            task.arguments(),
        )
    }

    private fun manifestTask(): WriteReleaseManifest {
        val project = ProjectBuilder.builder().withProjectDir(directory).build()
        val task = project.tasks.register("releaseManifest", WriteReleaseManifest::class.java).get()
        task.releaseVersion.set("3.0.1")
        task.artifacts.set(directory.resolve("dist"))
        task.minJava.set(21)
        task.policyArguments.set(ReleasePolicy(critical = false, minUpgradeFrom = "3.0.0").toolArguments())
        task.commit.set(COMMIT)
        task.publishedAt.set("2026-12-01T12:00:00Z")
        task.imageRepository.set("ghcr.io/modl-gg/modl")
        task.imageDigest.set(DIGEST)
        task.manifest.set(directory.resolve("build/release/manifest.json"))
        return task
    }

    private companion object {
        val COMMIT = "c".repeat(40)
        val DIGEST = "sha256:" + "d".repeat(64)
    }
}
