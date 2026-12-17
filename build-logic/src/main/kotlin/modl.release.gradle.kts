import gg.modl.build.GradleDaemonJvm
import gg.modl.build.ModlArtifacts
import gg.modl.build.modlArtifact
import gg.modl.build.release.ReleasePolicy
import gg.modl.build.release.ReleaseKeysResource
import gg.modl.build.release.ReleaseProperties
import gg.modl.build.release.VerifyCompatibilityShims
import gg.modl.build.release.VerifyDockerJava
import gg.modl.build.release.VerifyReleaseEnvelope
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
    description = "Builds the standalone modl server jar, the embedded server payload (modl-embedded-<v>.zip), the modl plugin jar, and the Fabric mod jar (modl-fabric-<v>.jar) into dist/ (or -Pmodl.distDir)"
    from(releaseJarFiles)
    into(distDirectory)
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

tasks.register<VerifyReleaseEnvelope>("verifyReleaseEnvelope") {
    classpath(releaseToolClasspath)
    releaseVersion = releaseVersionText
    envelope = releaseFileProperty(ReleaseProperties.ENVELOPE)
        .orElse(layout.buildDirectory.file("release/modl-release.json"))
    keys = releaseFileProperty(ReleaseProperties.KEYS)
        .orElse(layout.projectDirectory.file(ReleaseKeysResource.SOURCE))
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

val verifyRc1Shims = tasks.register<VerifyCompatibilityShims>("verifyRc1Shims") {
    shimList = layout.projectDirectory.file("releases/rc1-compat.txt")
    marker = "(?<![A-Za-z0-9])rc1(?![a-z0-9])|(?<![A-Z])Rc1(?![a-z0-9])|(?<![A-Za-z0-9])RC1(?![a-z0-9])"
    scan(layout.projectDirectory, providers)
    report = layout.buildDirectory.file("verify-rc1-shims/report.txt")
}

tasks.check {
    dependsOn(verifyDockerJava, verifyRc1Shims)
}
