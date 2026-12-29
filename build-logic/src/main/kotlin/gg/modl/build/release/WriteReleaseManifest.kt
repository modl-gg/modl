package gg.modl.build.release

import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.JavaExec
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Hashing the release artifacts again is cheaper than storing the manifest")
abstract class WriteReleaseManifest : JavaExec() {
    @get:Input
    abstract val releaseVersion: Property<String>

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val artifacts: DirectoryProperty

    @get:Input
    abstract val minJava: Property<Int>

    @get:Input
    abstract val policyArguments: ListProperty<String>

    @get:Input
    @get:Optional
    abstract val commit: Property<String>

    @get:Input
    @get:Optional
    abstract val publishedAt: Property<String>

    @get:Input
    @get:Optional
    abstract val imageRepository: Property<String>

    @get:Input
    @get:Optional
    abstract val imageDigest: Property<String>

    @get:OutputFile
    abstract val manifest: RegularFileProperty

    init {
        group = "distribution"
        description = "Writes the unsigned release manifest of the release artifacts with ReleaseManifestWriter"
        mainClass.set(MAIN_CLASS)
    }

    override fun exec() {
        setArgs(arguments())
        super.exec()
    }

    fun arguments(): List<String> = buildList {
        add("--version")
        add(releaseVersion.get())
        add("--artifacts")
        add(artifacts.get().asFile.absolutePath)
        add("--min-java")
        add(minJava.get().toString())
        add("--commit")
        add(required(commit, ReleaseProperties.COMMIT, "the 40 character commit the release is built from"))
        add("--published-at")
        add(required(publishedAt, ReleaseProperties.PUBLISHED_AT, "the publication time, for example 2026-12-01T12:00:00Z"))
        add("--image-repository")
        add(required(imageRepository, ReleaseProperties.IMAGE_REPOSITORY, "the image repository, for example ghcr.io/modl-gg/modl"))
        add("--image-digest")
        add(required(imageDigest, ReleaseProperties.IMAGE_DIGEST, "the pushed image digest sha256:<64 hex>"))
        addAll(policyArguments.get())
        add("--output")
        add(manifest.get().asFile.absolutePath)
    }

    private fun required(value: Property<String>, property: String, meaning: String): String =
        value.orNull ?: throw GradleException("$name needs -P$property: $meaning")

    companion object {
        const val MAIN_CLASS = "gg.modl.update.release.ReleaseManifestTool"
    }
}
