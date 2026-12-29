import gg.modl.build.jvm.GradleDaemonJvm
import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.release.CompatibilityShims
import gg.modl.build.release.ReleasePolicy
import gg.modl.build.release.ReleaseKeysResource
import gg.modl.build.release.ReleaseProperties
import gg.modl.build.release.VerifyCompatibilityShims
import gg.modl.build.release.VerifyDockerJava
import gg.modl.build.release.VerifyReleaseEnvelope
import gg.modl.build.release.WriteReleaseEnvelope
import gg.modl.build.release.WriteReleaseManifest
import gg.modl.build.release.destinationOf
import gg.modl.build.release.releaseDirectoryProperty
import gg.modl.build.release.releaseFileProperty
import gg.modl.build.release.releasePolicy

plugins {
    base
}

val releaseJars = configurations.dependencyScope("releaseJars")

val releaseJarFiles = configurations.resolvable("releaseJarFiles") {
    extendsFrom(releaseJars.get())
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
}

val releaseTool = configurations.dependencyScope("releaseTool")

val releaseToolClasspath = configurations.resolvable("releaseToolClasspath") {
    extendsFrom(releaseTool.get())
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_TOOL)
    }
}

val distDirectory = releaseDirectoryProperty(ReleaseProperties.DIST_DIR).orElse(layout.projectDirectory.dir("dist"))

val dist = tasks.register<Sync>("dist") {
    group = "distribution"
    description = "Builds the standalone modl server jar, the embedded server payload (modl-embedded-<v>.zip), the modl plugin jar, and the mod jars (modl-fabric-<v>.jar, modl-neoforge-<v>.jar, and modl-forge-<v>.jar) into dist/ (or -Pmodl.distDir)"
    from(releaseJarFiles)
    into(distDirectory)
    outputs.upToDateWhen { false }
}

val releaseVersionText = providers.gradleProperty(ReleaseProperties.VERSION)

val releaseArtifacts = releaseDirectoryProperty(ReleaseProperties.ARTIFACTS).orElse(destinationOf(dist))

val releaseManifestFile = releaseFileProperty(ReleaseProperties.MANIFEST)
    .orElse(layout.buildDirectory.file("release/manifest.json"))

val releaseImageDigest = providers.gradleProperty(ReleaseProperties.IMAGE_DIGEST)

tasks.register<WriteReleaseManifest>("releaseManifest") {
    classpath(releaseToolClasspath)
    releaseVersion = releaseVersionText
    artifacts = releaseArtifacts
    minJava = providers.gradleProperty(ReleaseProperties.SERVER_JAVA).map(String::toInt)
    policyArguments = releasePolicy().map(ReleasePolicy::toolArguments)
    commit = providers.gradleProperty(ReleaseProperties.COMMIT)
    publishedAt = providers.gradleProperty(ReleaseProperties.PUBLISHED_AT)
    imageRepository = providers.gradleProperty(ReleaseProperties.IMAGE_REPOSITORY)
    imageDigest = releaseImageDigest
    manifest = releaseManifestFile
}

val releaseEnvelopeFile = releaseFileProperty(ReleaseProperties.ENVELOPE)
    .orElse(layout.buildDirectory.file("release/modl-release.json"))

val releaseTrustedKeys = releaseFileProperty(ReleaseProperties.TRUSTED_KEYS)
    .orElse(layout.projectDirectory.file(ReleaseKeysResource.SOURCE))

tasks.register<WriteReleaseEnvelope>("releaseEnvelope") {
    classpath(releaseToolClasspath)
    payload = releaseManifestFile
    signatures = releaseFileProperty(ReleaseProperties.SIGNATURES)
        .orElse(layout.buildDirectory.file("release/signatures.txt"))
    keys = releaseTrustedKeys
    envelope = releaseEnvelopeFile
}

tasks.register<VerifyReleaseEnvelope>("verifyReleaseEnvelope") {
    classpath(releaseToolClasspath)
    releaseVersion = releaseVersionText
    envelope = releaseEnvelopeFile
    keys = releaseTrustedKeys
    payload = releaseManifestFile
    artifacts = releaseArtifacts
    imageJars = releaseDirectoryProperty(ReleaseProperties.IMAGE_JARS)
    imageDigest = releaseImageDigest
}

val verifyDockerJava = tasks.register<VerifyDockerJava>("verifyDockerJava") {
    dockerfile = layout.projectDirectory.file("Dockerfile")
    serverJava = providers.gradleProperty(ReleaseProperties.SERVER_JAVA).map(String::toInt)
    gradleJava = providers.fileContents(layout.projectDirectory.file(GradleDaemonJvm.FILE)).asText.map(GradleDaemonJvm::toolchainVersion)
    report = layout.buildDirectory.file("verify-docker-java/report.txt")
}

val verifyCompatibilityShims = tasks.register<VerifyCompatibilityShims>("verifyCompatibilityShims") {
    shimLists.from(fileTree(ReleasePolicy.DIRECTORY) { include("*${CompatibilityShims.LIST_SUFFIX}") })
    scan(layout.projectDirectory, providers)
    report = layout.buildDirectory.file("verify-compatibility-shims/report.txt")
}

tasks.check {
    dependsOn(verifyDockerJava, verifyCompatibilityShims)
}
