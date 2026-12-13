import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import gg.modl.build.ModlArtifacts
import gg.modl.build.ModlJavaExtension
import gg.modl.build.VerifyArchiveSize
import gg.modl.build.VerifyPlatformLinkage
import gg.modl.build.WriteEmbeddedPayloadPin
import gg.modl.build.fabric.FabricModLayout
import gg.modl.build.fabric.FabricRelocations
import gg.modl.build.fabric.FabricTarget
import gg.modl.build.fabric.ModlFabricExtension
import gg.modl.build.fabric.VerifyFabricMod
import gg.modl.build.fabric.WriteFabricModMetadata
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.versionCatalog
import net.fabricmc.loom.LoomGradleExtension
import net.fabricmc.loom.api.LoomGradleExtensionAPI
import net.fabricmc.loom.task.RemapJarTask
import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("modl.minecraft-module")
    id("com.gradleup.shadow")
}

val catalog = versionCatalog
fun catalogVersion(alias: String): String = catalog.findVersion(alias).orElseThrow {
    GradleException("Missing version $alias in gradle/libs.versions.toml")
}.requiredVersion

val target = FabricTarget.of(project) { key -> catalogVersion("fabric-minecraft-$key") }
val fabricApi = "${catalog.library("fabric-api").get().module}:${catalogVersion("fabric-api-${target.catalogKey}")}"
val minecraft = "${catalog.library("fabric-minecraft").get().module}:${target.minecraft}"
val loaderVersion = catalogVersion("fabric-loader")
val modArchiveName = "modl-fabric-${target.minecraft}"
val modJarBudgetBytes = 15_300_000L

pluginManager.apply(if (target.unobfuscated) "net.fabricmc.fabric-loom" else "net.fabricmc.fabric-loom-remap")
val loom = extensions.getByType<LoomGradleExtensionAPI>()
loom.serverOnlyMinecraftJar()
LoomGradleExtension.get(project).libraryProcessors.set(emptyList())

val modlFabric = extensions.create<ModlFabricExtension>("modlFabric").apply {
    families.convention(emptyList())
}

the<ModlJavaExtension>().apply {
    toolchain = maxOf(target.java, ModlJavaExtension.TOOLCHAIN_VERSION)
    release = target.java
    unmarkedPackages.add(FabricModLayout.MIXIN_PACKAGE)
}

val fabricRoot = layout.projectDirectory.dir("..")

sourceSets.main {
    java.srcDir(fabricRoot.dir("shared/java"))
    java.srcDir(modlFabric.families.map { names -> names.map { fabricRoot.dir("families/$it/java") } })
    resources.srcDir(fabricRoot.dir("shared/resources"))
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone.excludedPaths = ".*/build/generated/.*|.*/${FabricModLayout.MIXIN_PACKAGE.replace('.', '/')}/.*"
}

val modlShaded = configurations.dependencyScope("modlShaded")
val modlShadedClasspath = configurations.resolvable("modlShadedClasspath") {
    extendsFrom(modlShaded.get())
    attributes.addAllLater(configurations.runtimeClasspath.get().attributes)
    listOf("com.google.guava", "org.slf4j", "org.jspecify", "com.mojang", "com.github.retrooper", "net.kyori", "io.netty",
        "org.jetbrains", "com.google.errorprone", "com.google.code.findbugs", "com.google.j2objc", "org.checkerframework")
        .forEach { exclude(group = it) }
}
configurations.implementation {
    extendsFrom(modlShaded.get())
}

val embeddedServer = configurations.dependencyScope("embeddedServer")
val embeddedServerPayload = configurations.resolvable("embeddedServerPayload") {
    extendsFrom(embeddedServer.get())
    attributes {
        modlArtifact(objects, ModlArtifacts.EMBEDDED_SERVER)
    }
}

val gameConfiguration = if (target.unobfuscated) "implementation" else "modImplementation"

dependencies {
    "minecraft"(minecraft)
    if (!target.unobfuscated) "mappings"(loom.officialMojangMappings())
    gameConfiguration("net.fabricmc:fabric-loader:$loaderVersion")
    gameConfiguration(fabricApi)

    "modlShaded"(project(":minecraft:platforms:fabric:common"))
    "modlShaded"(project(":minecraft:core"))
    "modlShaded"(project(":minecraft:server-features"))
    "modlShaded"(project(":minecraft:api"))
    "modlShaded"(project(":proto")) { isTransitive = false }
    "modlShaded"(project(":libs:cirrus:cirrus-common"))
    "modlShaded"(project(":libs:libby:libby-core"))
    listOf("protobuf-java", "gson", "snakeyaml", "java-websocket", "lamp-common", "lamp-brigadier").forEach {
        "modlShaded"(catalog.library(it))
    }
    compileOnly(catalog.library("packetevents-api"))
    compileOnly(catalog.library("adventure-api"))
    "embeddedServer"(project(":backend"))
}

val modMetadata = tasks.register<WriteFabricModMetadata>("fabricModMetadata") {
    group = "build"
    description = "Writes fabric.mod.json and the mixin configuration for Minecraft ${target.minecraft}"
    modId = providers.gradleProperty("plugin.id")
    modName = providers.gradleProperty("plugin.name")
    modVersion = project.version.toString()
    modDescription = providers.gradleProperty("plugin.description")
    authors = providers.gradleProperty("plugin.author")
    url = providers.gradleProperty("plugin.url")
    this.minecraft = target.minecraft
    loader = loaderVersion
    java = target.java
    packetEventsAvailable = target.packetEventsAvailable
    refmap = !target.unobfuscated
    sources.from(sourceSets.main.map { it.java.srcDirs })
    outputDirectory = layout.buildDirectory.dir("generated/fabric-mod-metadata")
}

sourceSets.main {
    resources.srcDir(modMetadata)
}

if (!target.unobfuscated) {
    loom.mixin.useLegacyMixinAp.set(true)
    loom.mixin.defaultRefmapName.set(FabricModLayout.REFMAP)
    loom.mixin.add(sourceSets.main.get(), FabricModLayout.REFMAP)
}

val embeddedPayloadPin = tasks.register<WriteEmbeddedPayloadPin>("embeddedPayloadPin") {
    group = "build"
    description = "Pins the SHA-256 and size of the embedded server payload the mod downloads on its first embedded start"
    payload.from(embeddedServerPayload)
    payloadVersion = project.version.toString()
    outputDirectory = layout.buildDirectory.dir("embedded-payload-pin")
}

val bundledLicenses = listOf("cirrus-MIT.txt", "libby-MIT.txt", "signedvelocity-GPL-3.0.txt", "protovalidate-Apache-2.0.txt")

val shadowJar = tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName = modArchiveName
    archiveClassifier = if (target.unobfuscated) "" else "dev"
    configurations = listOf(modlShadedClasspath.get())
    FabricRelocations.ALL.forEach { relocation -> relocate(relocation.pattern, relocation.destination) }
    exclude("**/module-info.class", "META-INF/maven/**", "META-INF/proguard/**", "META-INF/*.kotlin_module", "google/protobuf/*.proto")
    from(layout.settingsDirectory.file("LICENSE"), layout.settingsDirectory.file("THIRD_PARTY_NOTICES.md"))
    from(layout.settingsDirectory.dir("licenses")) {
        into("META-INF/licenses")
    }
    from(embeddedPayloadPin) {
        into("modl-server")
    }
}

tasks.jar {
    archiveClassifier = "plain"
}

val modJarFile: Provider<RegularFile> = if (target.unobfuscated) {
    shadowJar.flatMap { it.archiveFile }
} else {
    val remapJar = tasks.named<RemapJarTask>("remapJar") {
        inputFile.set(shadowJar.flatMap { it.archiveFile })
        archiveBaseName = modArchiveName
        archiveClassifier = ""
    }
    remapJar.flatMap { it.archiveFile }
}

val verifyFabricMod = tasks.register<VerifyFabricMod>("verifyFabricMod") {
    group = "verification"
    description = "Verifies fabric.mod.json, the mixin configuration, the payload pin and the shading boundaries of the mod jar"
    modJar.set(modJarFile)
    payload.from(embeddedServerPayload)
    expectedVersion = project.version.toString()
    this.minecraft = target.minecraft
    java = target.java
    requiredLicenses = bundledLicenses
    report = layout.buildDirectory.file("verify-fabric-mod/report.txt")
}

val verifyModJarSize = tasks.register<VerifyArchiveSize>("verifyModJarSize") {
    group = "verification"
    description = "Fails when the Fabric mod jar grows past its size budget; hosting panels limit uploads"
    archive.set(modJarFile)
    maximumBytes = modJarBudgetBytes
    report = layout.buildDirectory.file("verify-mod-jar-size/report.txt")
}

val verifyModLinkage = tasks.register<VerifyPlatformLinkage>("verifyModLinkage") {
    group = "verification"
    description = "Verifies that every class the mod reaches loads on Java ${target.java} and links against the libraries " +
        "Minecraft ${target.minecraft} and Fabric provide"
    pluginJar = shadowJar.flatMap { it.archiveFile }
    report = layout.buildDirectory.file("verify-mod-linkage/report.txt")
    pluginPackages.add("gg.modl")
    runtimeLoadedPackages.set(emptySet())
    platform(FabricModLayout.MOD_METADATA, javaVersion = target.java) {
        serverLibraryPackages.addAll("com.google.common", "com.mojang.brigadier", "org.slf4j", "io.netty", "net.minecraft",
            "net.fabricmc", "com.mojang.authlib")
        serverLibraries.from(configurations.compileClasspath.map { classpath -> classpath.filter { it.isFile } })
    }
}

tasks.check {
    dependsOn(verifyFabricMod, verifyModJarSize, verifyModLinkage)
}

tasks.assemble {
    dependsOn(modJarFile)
}

configurations.consumable("releaseJarElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
    outgoing.artifact(modJarFile)
}
