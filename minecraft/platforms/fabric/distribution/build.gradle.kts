import gg.modl.build.ModlArtifacts
import gg.modl.build.PluginJarContents
import gg.modl.build.VerifyArchiveSize
import gg.modl.build.WriteEmbeddedPayloadPin
import gg.modl.build.fabric.FabricModLayout
import gg.modl.build.fabric.FabricRelocations
import gg.modl.build.fabric.FabricTargets
import gg.modl.build.fabric.VerifyFabricMod
import gg.modl.build.fabric.WriteFabricModMetadata
import gg.modl.build.modlArtifact

plugins {
    id("modl.java")
    id("com.gradleup.shadow")
}

group = "gg.modl.fabric"

java {
    disableAutoTargetJvm()
}

val fabricTargets = FabricTargets.parse(providers.fileContents(layout.settingsDirectory.file(FabricTargets.FILE)).asText.get())

val adapters = configurations.dependencyScope("adapters")
val adapterJarFiles = configurations.resolvable("adapterJarFiles") {
    extendsFrom(adapters.get())
    isTransitive = false
    attributes {
        modlArtifact(objects, ModlArtifacts.FABRIC_ADAPTER)
    }
}

val runtimeLoadedLibraries = configurations.dependencyScope("runtimeLoadedLibraries")
val runtimeLoadedLibraryFiles = configurations.resolvable("runtimeLoadedLibraryFiles") {
    extendsFrom(runtimeLoadedLibraries.get())
    isTransitive = false
    attributes.addAllLater(configurations.runtimeClasspath.get().attributes)
}

val embeddedServer = configurations.dependencyScope("embeddedServer")
val embeddedServerPayload = configurations.resolvable("embeddedServerPayload") {
    extendsFrom(embeddedServer.get())
    attributes {
        modlArtifact(objects, ModlArtifacts.EMBEDDED_SERVER)
    }
}

dependencies {
    implementation(project(":minecraft:platforms:fabric:common"))
    implementation(project(":minecraft:core"))
    implementation(project(":minecraft:server-features"))
    implementation(project(":libs:cirrus:cirrus-common"))
    implementation(project(":libs:libby:libby-core"))
    fabricTargets.forEach { "adapters"(project(":minecraft:platforms:fabric:${it.projectName}")) }
    "runtimeLoadedLibraries"(project(":proto"))
    "embeddedServer"(project(":backend"))
}

val modMetadata = tasks.register<WriteFabricModMetadata>("fabricModMetadata") {
    group = "build"
    description = "Writes the fabric.mod.json that nests one adapter per supported Minecraft version"
    modId = providers.gradleProperty("plugin.id")
    modName = providers.gradleProperty("plugin.name")
    modVersion = project.version.toString()
    modDescription = providers.gradleProperty("plugin.description")
    authors = providers.gradleProperty("plugin.author")
    url = providers.gradleProperty("plugin.url")
    loader = libs.versions.fabric.loader
    adapterJars.from(adapterJarFiles)
    outputDirectory = layout.buildDirectory.dir("generated/fabric-mod-metadata")
}

val embeddedPayloadPin = tasks.register<WriteEmbeddedPayloadPin>("embeddedPayloadPin") {
    group = "build"
    description = "Pins the SHA-256 and size of the embedded server payload the mod downloads on its first embedded start"
    payload.from(embeddedServerPayload)
    payloadVersion = project.version.toString()
    outputDirectory = layout.buildDirectory.dir("embedded-payload-pin")
}

tasks.shadowJar {
    archiveBaseName = FabricModLayout.OUTER_ARCHIVE_NAME
    archiveClassifier = ""
    FabricRelocations.ALL.forEach { relocation -> relocate(relocation.pattern, relocation.destination) }
    exclude("**/module-info.class", "META-INF/maven/**", "META-INF/proguard/**", "META-INF/*.kotlin_module")
    from(modMetadata)
    from(layout.settingsDirectory.file("LICENSE"), layout.settingsDirectory.file("THIRD_PARTY_NOTICES.md"))
    from(layout.settingsDirectory.dir("licenses")) {
        into(PluginJarContents.LICENSES_DIRECTORY)
    }
    from(embeddedPayloadPin) {
        into(FabricModLayout.PAYLOAD_PIN_DIRECTORY)
    }
    from(runtimeLoadedLibraryFiles) {
        into(FabricModLayout.BUNDLED_LIBRARIES_DIRECTORY)
    }
    from(adapterJarFiles) {
        into(FabricModLayout.NESTED_JARS_DIRECTORY)
    }
}

val modJarFile = tasks.shadowJar.flatMap { it.archiveFile }

val verifyFabricMod = tasks.register<VerifyFabricMod>("verifyFabricMod") {
    group = "verification"
    description = "Verifies the Fabric mod jar: its metadata, the nested Minecraft adapters, the payload pin, the bundled libraries, " +
        "and the shading boundaries"
    modJar.set(modJarFile)
    payload.from(embeddedServerPayload)
    bundledLibraries.from(runtimeLoadedLibraryFiles)
    modId = providers.gradleProperty("plugin.id")
    expectedVersion = project.version.toString()
    adapterIds = fabricTargets.map { it.adapterId }.toSet()
    requiredLicenses = PluginJarContents.BUNDLED_LICENSES
    report = layout.buildDirectory.file("verify-fabric-mod/report.txt")
}

val verifyModJarSize = tasks.register<VerifyArchiveSize>("verifyModJarSize") {
    group = "verification"
    description = "Fails when the Fabric mod jar grows past its size budget; hosting panels limit uploads"
    archive.set(modJarFile)
    maximumBytes = PluginJarContents.UPLOAD_BUDGET_BYTES
    report = layout.buildDirectory.file("verify-mod-jar-size/report.txt")
}

tasks.shadowJar {
    finalizedBy(verifyFabricMod, verifyModJarSize)
}

tasks.check {
    dependsOn(verifyFabricMod, verifyModJarSize)
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

configurations.consumable("releaseJarElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
    outgoing.artifact(modJarFile)
}
