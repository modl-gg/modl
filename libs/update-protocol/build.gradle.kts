import gg.modl.build.buildSwitch
import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.jvm.GenerateJavaConstants
import gg.modl.build.release.ReleaseKeysResource
import gg.modl.build.release.ReleaseProperties

plugins {
    id("modl.java")
    `java-test-fixtures`
}

group = "gg.modl"
description = "modl update protocol: versions, compatibility, signed releases and update state files"

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val releaseKeysFile = providers.gradleProperty(ReleaseProperties.BUNDLED_KEYS)

tasks.processResources {
    inputs.property("releaseKeysFile", releaseKeysFile.orElse(""))
    if (releaseKeysFile.isPresent) {
        val override = layout.settingsDirectory.file(releaseKeysFile.get())
        exclude(ReleaseKeysResource.PATH)
        from(override) {
            into(ReleaseKeysResource.DIRECTORY)
            rename { ReleaseKeysResource.FILE_NAME }
        }
    }
}

val serverJava = providers.gradleProperty("modl.serverJava")
val buildContractDirectory = layout.buildDirectory.dir("generated/build-contract")

val generateBuildContract = tasks.register("generateBuildContract") {
    group = "build"
    description = "Writes BuildContract, the Java release the server and the embedded panel need, from modl.serverJava"
    val minJava = serverJava
    val output = buildContractDirectory
    inputs.property("serverJava", minJava)
    outputs.dir(output)
    doLast {
        output.get().asFile.deleteRecursively()
        val source = output.get().file("gg/modl/update/host/BuildContract.java").asFile
        source.parentFile.mkdirs()
        source.writeText(
            "package gg.modl.update.host;\n\npublic final class BuildContract {\n    public static final int MIN_JAVA = " +
                minJava.get().toInt() + ";\n\n    private BuildContract() {\n    }\n}\n"
        )
    }
}

val generateReleaseKeysLayout = tasks.register<GenerateJavaConstants>("generateReleaseKeysLayout") {
    className = ReleaseKeysResource.RUNTIME_LAYOUT_CLASS
    constants = ReleaseKeysResource.RUNTIME_LAYOUT_CONSTANTS
    outputDirectory = layout.buildDirectory.dir("generated/sources/releaseKeysLayout/java/main")
}

sourceSets.main {
    java.srcDir(generateBuildContract)
    java.srcDir(generateReleaseKeysLayout)
}

val tool = sourceSets.create("tool") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}

sourceSets.test {
    compileClasspath += tool.output
    runtimeClasspath += tool.output
}

val toolJar = tasks.register<Jar>("toolJar") {
    group = "build"
    description = "Packs the release tools: the release manifest writer, the release envelope writer, and the release envelope check"
    archiveClassifier = "tool"
    from(tool.output)
}

val verifyReleaseKeys = tasks.register<JavaExec>("verifyReleaseKeys") {
    group = "verification"
    description = "Checks the release keys this build bundles: every line has a role and an Ed25519 key, and the roles are complete"
    val keys = tasks.processResources.map { it.destinationDir.resolve(ReleaseKeysResource.PATH) }
    val report = layout.buildDirectory.file("verify-release-keys/report.txt")
    classpath(tool.runtimeClasspath)
    mainClass = "gg.modl.update.release.ReleaseKeysCheck"
    dependsOn(tasks.processResources)
    inputs.file(keys).withPathSensitivity(PathSensitivity.NONE)
    outputs.file(report)
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("--keys", keys.get().absolutePath, "--report", report.get().asFile.absolutePath)
    })
}

tasks.jar {
    dependsOn(verifyReleaseKeys)
}

tasks.check {
    dependsOn(verifyReleaseKeys)
}

configurations.consumable("releaseToolElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_TOOL)
    }
    outgoing.artifact(toolJar)
    outgoing.artifact(tasks.jar)
}

val surfaceFixtureSources = layout.projectDirectory.dir("src/testFixtures/resources/gg/modl/update")
val regenerateSurfaceFixtures = providers.buildSwitch("modl.regenerateSurfaceFixtures")

tasks.test {
    inputs.property("regenerateSurfaceFixtures", regenerateSurfaceFixtures)
    systemProperty("modl.surfaceFixtureSources", surfaceFixtureSources.asFile.absolutePath)
    systemProperty("modl.regenerateSurfaceFixtures", regenerateSurfaceFixtures.get())
}
