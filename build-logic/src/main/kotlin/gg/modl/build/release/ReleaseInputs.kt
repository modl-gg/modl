package gg.modl.build.release

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider

object ReleaseProperties {
    const val VERSION = "modl.version"
    const val SERVER_JAVA = "modl.serverJava"
    const val POLICY = "modl.releasePolicy"
    const val DIST_DIR = "modl.distDir"
    const val ARTIFACTS = "modl.releaseArtifacts"
    const val MANIFEST = "modl.releaseManifestFile"
    const val ENVELOPE = "modl.releaseEnvelope"
    const val SIGNATURES = "modl.releaseSignatures"
    const val BUNDLED_KEYS = "modl.releaseKeysFile"
    const val TRUSTED_KEYS = "modl.releaseTrustedKeys"
    const val COMMIT = "modl.releaseCommit"
    const val PUBLISHED_AT = "modl.releasePublishedAt"
    const val IMAGE_REPOSITORY = "modl.releaseImageRepository"
    const val IMAGE_DIGEST = "modl.releaseImageDigest"
    const val IMAGE_JARS = "modl.releaseImageJars"
}

fun Project.releasePolicyFile(): Provider<RegularFile> {
    val root = layout.settingsDirectory
    return providers.gradleProperty(ReleaseProperties.POLICY).map { root.file(it) }
        .orElse(providers.gradleProperty(ReleaseProperties.VERSION).map { root.file("${ReleasePolicy.DIRECTORY}/${ReleasePolicy.fileName(it)}") })
}

fun Project.releasePolicy(): Provider<ReleasePolicy> {
    val file = releasePolicyFile()
    val text = providers.of(ReleasePolicyText::class.java) {
        parameters.file.set(file)
    }
    return text.map { ReleasePolicy.parse(it, file.get().asFile.path) }
}

fun Project.releaseFileProperty(property: String): Provider<RegularFile> {
    val root = layout.projectDirectory
    return providers.gradleProperty(property).map { root.file(it) }
}

fun Project.releaseDirectoryProperty(property: String): Provider<Directory> {
    val root = layout.projectDirectory
    return providers.gradleProperty(property).map { root.dir(it) }
}

fun Project.destinationOf(sync: TaskProvider<Sync>): Provider<Directory> {
    val root = layout.projectDirectory
    return sync.map { root.dir(it.destinationDir.absolutePath) }
}
