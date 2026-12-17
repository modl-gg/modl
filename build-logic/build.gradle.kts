plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.errorprone.gradle.plugin)
    implementation(libs.snakeyaml)
    implementation(libs.asm)
    implementation(libs.asm.commons)
    implementation(libs.fabric.loom)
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
            implementationClass = "gg.modl.build.ModlRepositories"
        }
        create("modlFabricRepositories") {
            id = "modl.fabric-repositories"
            implementationClass = "gg.modl.build.fabric.FabricRepositories"
        }
        create("modlFabricProjects") {
            id = "modl.fabric-projects"
            implementationClass = "gg.modl.build.fabric.FabricProjects"
        }
    }
}

val serverLibraryIndexFixture =
    layout.projectDirectory.file("../minecraft/core/src/test/resources/gg/modl/minecraft/core/embedded/server-library-index.txt")

val embeddedPayloadPinFixture =
    layout.projectDirectory.file("../minecraft/core/src/test/resources/gg/modl/minecraft/core/embedded/payload-pin.txt")

val fabricTargets = layout.projectDirectory.file("../minecraft/platforms/fabric/targets.json")

val fabricTargetsSchema = layout.projectDirectory.file("../minecraft/platforms/fabric/targets.schema.json")

val versionCatalogFile = layout.projectDirectory.file("../gradle/libs.versions.toml")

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
    inputs.file(fabricTargets).withPropertyName("fabricTargets").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.fabricTargets", fabricTargets.asFile.absolutePath)
    inputs.file(fabricTargetsSchema).withPropertyName("fabricTargetsSchema").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.fabricTargetsSchema", fabricTargetsSchema.asFile.absolutePath)
    inputs.file(versionCatalogFile).withPropertyName("versionCatalog").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("modl.versionCatalog", versionCatalogFile.asFile.absolutePath)
}
