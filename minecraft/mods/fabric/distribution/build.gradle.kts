import gg.modl.build.jar.DistributionJarLayout
import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.jar.ModuleHost
import gg.modl.build.jar.PluginJarContents
import gg.modl.build.jar.PluginRelocations
import gg.modl.build.jar.VerifyArchiveSize
import gg.modl.build.payload.WriteEmbeddedPayloadPin
import gg.modl.build.fabric.FabricModLayout
import gg.modl.build.fabric.VerifyFabricMod
import gg.modl.build.fabric.WriteFabricModMetadata
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModRequirements
import gg.modl.build.mods.ModTargets
import gg.modl.build.requirements.WritePluginRequirements

plugins {
    id("modl.java")
    id("com.gradleup.shadow")
}

group = "gg.modl.fabric"

java {
    disableAutoTargetJvm()
}

val fabricTargets = ModTargets.read(providers, layout.settingsDirectory, ModLoader.FABRIC)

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
    implementation(project(":minecraft:mods:fabric:common"))
    implementation(project(ModdedLayout.OUTER_PROJECT))
    implementation(project(":minecraft:core"))
    implementation(project(":minecraft:server-features"))
    implementation(project(":minecraft:platforms:voice-svc"))
    implementation(project(":minecraft:platforms:voice-plasmo"))
    implementation(project(":libs:cirrus:cirrus-common"))
    implementation(project(":libs:libby:libby-core"))
    fabricTargets.forEach { "adapters"(project(it.projectPath)) }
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

val pluginRequirements = tasks.register<WritePluginRequirements>("pluginRequirements") {
    group = "build"
    description = "Writes what each server this jar supports must have, which a running modl checks before it installs this version"
    requirements = libs.versions.fabric.loader.map { minimum -> ModRequirements.of(fabricTargets, FabricModLayout.LOADER_MOD) { minimum } }
    outputDirectory = layout.buildDirectory.dir("plugin-requirements")
}

tasks.shadowJar {
    archiveBaseName = ModLoader.FABRIC.archiveName
    archiveClassifier = ""
    DistributionJarLayout.pack(
        this,
        layout.settingsDirectory,
        ModRelocations.ALL,
        embeddedPayloadPin.flatMap { it.outputDirectory },
        pluginRequirements.flatMap { it.outputDirectory },
        project.configurations.runtimeClasspath.get(),
        runtimeLoadedLibraryFiles.get(),
    )
    from(modMetadata)
    from(adapterJarFiles) {
        into(FabricModLayout.NESTED_JARS_DIRECTORY)
    }
}

val modJarFile = tasks.shadowJar.flatMap { it.archiveFile }

val verifyFabricMod = tasks.register<VerifyFabricMod>("verifyFabricMod") {
    group = "verification"
    description = "Verifies the Fabric mod jar against the modules it packs: its metadata, the nested Minecraft adapters, " +
        "the payload pin, the bundled libraries, license texts, and the shading boundaries"
    distributionJar = modJarFile
    payload.from(embeddedServerPayload)
    packs(configurations.runtimeClasspath.get())
    bundles(runtimeLoadedLibraryFiles.get())
    hosts = setOf(ModuleHost.FABRIC)
    expectedVersion = project.version.toString()
    runtimeLoaded = PluginRelocations.SHARED_CLASS_LOADER
    shaded = ModRelocations.SHADED_ONLY
    modId = providers.gradleProperty("plugin.id")
    adapterIds = fabricTargets.map { FabricModLayout.adapterId(it.projectName) }.toSet()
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
