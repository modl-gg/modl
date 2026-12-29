import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.jar.DistributionJarLayout
import gg.modl.build.jar.ModuleHost
import gg.modl.build.jar.PackageRelocation
import gg.modl.build.jar.PluginJarContents
import gg.modl.build.jar.PluginRelocations
import gg.modl.build.jar.VerifyArchiveSize
import gg.modl.build.jar.VerifyPluginJar
import gg.modl.build.jvm.ModlJavaExtension
import gg.modl.build.linkage.VerifyPlatformLinkage
import gg.modl.build.payload.PayloadPinNormalization
import gg.modl.build.payload.WriteEmbeddedPayloadPin
import gg.modl.build.requirements.PluginHostRequirements
import gg.modl.build.requirements.WritePluginRequirements

plugins {
    id("modl.java")
    id("com.gradleup.shadow")
}

group = "gg.modl"

java {
    disableAutoTargetJvm()
}

val oldestPluginJava = ModlJavaExtension.minecraftJava(providers).get()
val platformJavaVersions = mapOf(
    ModuleHost.SPIGOT to oldestPluginJava,
    ModuleHost.VELOCITY to ModlJavaExtension.velocityJava(providers).get(),
    ModuleHost.BUNGEECORD to oldestPluginJava,
)

fun serverLibraryFiles(name: String) = configurations.dependencyScope(name).let { scope ->
    scope to configurations.resolvable("${name}Files") {
        extendsFrom(scope.get())
        isTransitive = false
    }
}

val (legacySpigotServerLibraries, legacySpigotServerLibraryFiles) = serverLibraryFiles("legacySpigotServerLibraries")
val (legacyBungeeServerLibraries, legacyBungeeServerLibraryFiles) = serverLibraryFiles("legacyBungeeServerLibraries")
val (legacyVelocityServerLibraries, legacyVelocityServerLibraryFiles) = serverLibraryFiles("legacyVelocityServerLibraries")
val (legacyAdventureLibraries, legacyAdventureLibraryFiles) = serverLibraryFiles("legacyAdventureLibraries")

val adventurePackages = listOf("net.kyori")
val adventurePackagesPacketEventsRelocates = listOf("net.kyori.adventure.text.serializer", "net.kyori.option")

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
    implementation(project(":minecraft:core"))
    implementation(project(":minecraft:server-features"))
    implementation(project(":minecraft:platforms:spigot"))
    implementation(project(":minecraft:platforms:spigot-sv"))
    implementation(project(":minecraft:platforms:velocity"))
    implementation(project(":minecraft:platforms:bungee"))

    embeddedServer(project(":backend"))
    runtimeLoadedLibraries(project(":proto"))

    legacySpigotServerLibraries(libs.spigot.legacy.gson)
    legacySpigotServerLibraries(libs.spigot.legacy.guava)
    legacySpigotServerLibraries(libs.spigot.legacy.snakeyaml)
    legacySpigotServerLibraries(libs.spigot.legacy.netty)
    legacyBungeeServerLibraries(libs.bungeecord.legacy.guava)
    legacyVelocityServerLibraries(libs.velocity.legacy.guava)
    legacyAdventureLibraries(libs.adventure.legacy.api)
    legacyAdventureLibraries(libs.adventure.legacy.key)
    legacyAdventureLibraries(libs.examination.legacy.api)
    legacyAdventureLibraries(libs.examination.legacy.string)
}

val embeddedPayloadPin = tasks.register<WriteEmbeddedPayloadPin>("embeddedPayloadPin") {
    group = "build"
    description = "Pins the SHA-256 and size of the embedded server payload the plugin downloads on its first embedded start"
    payload.from(embeddedServerPayload)
    payloadVersion = project.version.toString()
    outputDirectory = layout.buildDirectory.dir("embedded-payload-pin")
}

val pluginRequirements = tasks.register<WritePluginRequirements>("pluginRequirements") {
    group = "build"
    description = "Writes what each server this jar supports must have, which a running modl checks before it installs this version"
    requirements = libs.versions.packetevents.minimum.map { PluginHostRequirements.of(platformJavaVersions, it) }
    outputDirectory = layout.buildDirectory.dir("plugin-requirements")
}

tasks.shadowJar {
    archiveBaseName.set("modl")
    archiveClassifier.set("")
    DistributionJarLayout.pack(
        this,
        layout.settingsDirectory,
        PluginRelocations.ALL,
        embeddedPayloadPin.flatMap { it.outputDirectory },
        pluginRequirements.flatMap { it.outputDirectory },
        project.configurations.runtimeClasspath.get(),
        runtimeLoadedLibraryFiles.get(),
    )
}

val verifyDistribution = tasks.register<VerifyPluginJar>("verifyDistribution") {
    group = "verification"
    description = "Verifies the plugin jar against the modules it packs: descriptors, embedded server payload and its pin, " +
        "bundled libraries, license texts, and shading boundaries"
    distributionJar = tasks.shadowJar.flatMap { it.archiveFile }
    payload.from(embeddedServerPayload)
    packs(configurations.runtimeClasspath.get())
    bundles(runtimeLoadedLibraryFiles.get())
    hosts = platformJavaVersions.keys
    platformJava = platformJavaVersions
    expectedVersion = project.version.toString()
    runtimeLoaded = PluginRelocations.ALL
    shaded = emptyList()
    report = layout.buildDirectory.file("verify-distribution/report.txt")
}

val verifyPluginJarSize = tasks.register<VerifyArchiveSize>("verifyPluginJarSize") {
    group = "verification"
    description = "Fails when the plugin jar grows past its size budget; hosting panels limit plugin uploads"
    archive = tasks.shadowJar.flatMap { it.archiveFile }
    maximumBytes = PluginJarContents.UPLOAD_BUDGET_BYTES
    report = layout.buildDirectory.file("verify-plugin-jar-size/report.txt")
}

PayloadPinNormalization.ignoreIn(project)

val verifyPlatformLinkage = tasks.register<VerifyPlatformLinkage>("verifyPlatformLinkage") {
    group = "verification"
    description = "Verifies that every plugin class reachable on a platform loads on its oldest supported Java and " +
        "links against the libraries its oldest supported server bundles"
    pluginJar = tasks.shadowJar.flatMap { it.archiveFile }
    runtimeLoadedLibraries.from(runtimeLoadedLibraryFiles)
    report = layout.buildDirectory.file("verify-platform-linkage/report.txt")
    runtimeLoadedPackages.addAll(PluginRelocations.ALL.map(PackageRelocation::destination))
    platform(ModuleHost.SPIGOT.requiredDescriptor(), javaVersion = platformJavaVersions.getValue(ModuleHost.SPIGOT)) {
        runtimeGates.add("gg.modl.minecraft.spigot.boot.SignedVelocityBootstrap")
        serverLibraryPackages.addAll("com.google.gson", "com.google.common", "org.yaml.snakeyaml", "io.netty")
        serverLibraryPackages.addAll(adventurePackages)
        unavailableServerPackages.addAll(adventurePackagesPacketEventsRelocates)
        serverLibraries.from(legacySpigotServerLibraryFiles, legacyAdventureLibraryFiles)
    }
    platform(ModuleHost.BUNGEECORD.requiredDescriptor(), javaVersion = platformJavaVersions.getValue(ModuleHost.BUNGEECORD)) {
        serverLibraryPackages.add("com.google.common")
        serverLibraryPackages.addAll(adventurePackages)
        unavailableServerPackages.addAll(adventurePackagesPacketEventsRelocates)
        serverLibraries.from(legacyBungeeServerLibraryFiles, legacyAdventureLibraryFiles)
    }
    platform(ModuleHost.VELOCITY.requiredDescriptor(), javaVersion = platformJavaVersions.getValue(ModuleHost.VELOCITY)) {
        serverLibraryPackages.add("com.google.common")
        serverLibraries.from(legacyVelocityServerLibraryFiles)
    }
}

tasks.shadowJar {
    finalizedBy(verifyDistribution, verifyPluginJarSize, verifyPlatformLinkage)
}

tasks.check {
    dependsOn(verifyDistribution, verifyPluginJarSize, verifyPlatformLinkage)
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

configurations.consumable("releaseJarElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
    outgoing.artifact(tasks.shadowJar)
}
