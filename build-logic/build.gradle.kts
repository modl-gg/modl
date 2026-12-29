plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.errorprone.gradle.plugin)
    implementation(libs.snakeyaml)
    implementation(libs.asm)
    implementation(libs.asm.commons)
    implementation(libs.fabric.loom)
    implementation(libs.moddev.gradle)
    implementation(libs.shadow.gradle.plugin)
    compileOnly(platform(libs.spring.boot.dependencies))
    compileOnly(libs.flyway.core)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

gradlePlugin {
    plugins {
        create("modlRepositories") {
            id = "modl.repositories"
            implementationClass = "gg.modl.build.dependency.ModlRepositories"
        }
        create("modlModProjects") {
            id = "modl.mod-projects"
            implementationClass = "gg.modl.build.mods.ModProjects"
        }
    }
}

val serverLibraryIndexFixture =
    layout.projectDirectory.file("../minecraft/core/src/test/resources/gg/modl/minecraft/core/embedded/payload/server-library-index.txt")

val embeddedPayloadPinFixture =
    layout.projectDirectory.file("../minecraft/core/src/test/resources/gg/modl/minecraft/core/embedded/payload-pin.txt")

val updateProtocolSources = layout.projectDirectory.dir("../libs/update-protocol/src")

val pluginRequirementsFixture = updateProtocolSources.file("testFixtures/resources/gg/modl/update/plugin-requirements.txt")

val pluginRequirementsReader = updateProtocolSources.file("main/java/gg/modl/update/plugin/PluginRequirements.java")

val modsDirectory = layout.projectDirectory.dir("../minecraft/mods")

val versionCatalogFile = layout.projectDirectory.file("../gradle/libs.versions.toml")

val compatibilityShimMarkersFixture = layout.projectDirectory.file("../.github/compatibility-shim-markers.txt")

val releaseVersionsFixture =
    layout.projectDirectory.file("../libs/update-protocol/src/test/resources/gg/modl/update/release-versions.txt")

tasks.test {
    useJUnitPlatform()
    inputs.file(releaseVersionsFixture).withPropertyName("releaseVersionsFixture").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.releaseVersionsFixture", releaseVersionsFixture.asFile.absolutePath)
    inputs.file(serverLibraryIndexFixture).withPropertyName("serverLibraryIndexFixture").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.serverLibraryIndexFixture", serverLibraryIndexFixture.asFile.absolutePath)
    inputs.file(embeddedPayloadPinFixture).withPropertyName("embeddedPayloadPinFixture").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.embeddedPayloadPinFixture", embeddedPayloadPinFixture.asFile.absolutePath)
    inputs.file(pluginRequirementsFixture).withPropertyName("pluginRequirementsFixture").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.pluginRequirementsFixture", pluginRequirementsFixture.asFile.absolutePath)
    inputs.file(pluginRequirementsReader).withPropertyName("pluginRequirementsReader").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.pluginRequirementsReader", pluginRequirementsReader.asFile.absolutePath)
    inputs.files(fileTree(modsDirectory) { include("targets.schema.json", "*/targets.json", "*/families/**") })
        .withPropertyName("modTargets").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("modl.modsDirectory", modsDirectory.asFile.absolutePath)
    inputs.file(compatibilityShimMarkersFixture).withPropertyName("compatibilityShimMarkersFixture").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.compatibilityShimMarkersFixture", compatibilityShimMarkersFixture.asFile.absolutePath)
    inputs.file(versionCatalogFile).withPropertyName("versionCatalog").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.versionCatalog", versionCatalogFile.asFile.absolutePath)
}
