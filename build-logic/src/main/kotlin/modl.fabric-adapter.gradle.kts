import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import gg.modl.build.ModlArtifacts
import gg.modl.build.ModlJavaExtension
import gg.modl.build.ModlPackages
import gg.modl.build.ModuleHost
import gg.modl.build.PackageRelocation
import gg.modl.build.PluginRelocations
import gg.modl.build.VerifyPlatformLinkage
import gg.modl.build.fabric.FabricModLayout
import gg.modl.build.fabric.FabricRelocations
import gg.modl.build.fabric.FabricTarget
import gg.modl.build.fabric.FabricTargets
import gg.modl.build.fabric.ModlFabricExtension
import gg.modl.build.fabric.WriteFabricAdapterMetadata
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.versionCatalog
import net.fabricmc.loom.LoomGradleExtension
import net.fabricmc.loom.api.LoomGradleExtensionAPI
import net.fabricmc.loom.task.RemapJarTask
import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("modl.minecraft-module")
    id("modl.mockito-agent")
    id("com.gradleup.shadow")
}

val catalog = versionCatalog
fun catalogVersion(alias: String): String = catalog.findVersion(alias).orElseThrow {
    GradleException("Missing version $alias in gradle/libs.versions.toml")
}.requiredVersion

val target = FabricTarget.of(project, FabricTargets.parse(providers.fileContents(layout.settingsDirectory.file(FabricTargets.FILE)).asText.get()))
val adapterModId = FabricModLayout.adapterId(project.name)
val fabricApi = "${catalog.library("fabric-api").get().module}:${catalogVersion("fabric-api-${target.catalogKey}")}"
val minecraft = "${catalog.library("fabric-minecraft").get().module}:${target.minecraft}"
val loaderVersion = catalogVersion("fabric-loader")

pluginManager.apply(if (target.unobfuscated) "net.fabricmc.fabric-loom" else "net.fabricmc.fabric-loom-remap")
val loom = extensions.getByType<LoomGradleExtensionAPI>()
loom.serverOnlyMinecraftJar()
LoomGradleExtension.get(project).libraryProcessors.set(emptyList())

val modlFabric = extensions.create<ModlFabricExtension>("modlFabric").apply {
    families.convention(emptyList())
}

the<ModlJavaExtension>().apply {
    host = ModuleHost.FABRIC
    toolchain = ModlJavaExtension.serverJava(providers).map { maxOf(target.java, it) }
    release = target.java
    unmarkedPackages.add(FabricModLayout.MIXIN_PACKAGE)
}

val fabricRoot = layout.projectDirectory.dir("..")

sourceSets.main {
    java.srcDir(fabricRoot.dir("shared/java"))
    java.srcDir(modlFabric.families.map { names -> names.map { fabricRoot.dir("families/$it/java") } })
    resources.srcDir(fabricRoot.dir("shared/resources"))
}

sourceSets.test {
    java.srcDir(fabricRoot.dir("shared/test"))
    java.srcDir(modlFabric.families.map { names -> names.map { fabricRoot.dir("families/$it/test") } })
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone.excludedPaths = ".*/build/generated/.*|.*/${FabricModLayout.MIXIN_PACKAGE.replace('.', '/')}/.*"
}

val outerMod = configurations.dependencyScope("outerMod")
configurations.compileOnly {
    extendsFrom(outerMod.get())
}
configurations.testImplementation {
    extendsFrom(outerMod.get())
}

val shippedMod = configurations.dependencyScope("shippedMod")
val shippedModJar = configurations.resolvable("shippedModJar") {
    extendsFrom(shippedMod.get())
    isTransitive = false
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
}

val runtimeLoadedLibraries = configurations.dependencyScope("runtimeLoadedLibraries")
val runtimeLoadedLibraryFiles = configurations.resolvable("runtimeLoadedLibraryFiles") {
    extendsFrom(runtimeLoadedLibraries.get())
    isTransitive = false
    attributes.addAllLater(configurations.runtimeClasspath.get().attributes)
}

val gameConfiguration = if (target.unobfuscated) "implementation" else "modImplementation"

dependencies {
    "minecraft"(minecraft)
    if (!target.unobfuscated) "mappings"(loom.officialMojangMappings())
    gameConfiguration("net.fabricmc:fabric-loader:$loaderVersion")
    gameConfiguration(fabricApi)

    "outerMod"(project(":minecraft:platforms:fabric:common"))
    "outerMod"(project(":minecraft:core"))
    "outerMod"(project(":minecraft:server-features"))
    "outerMod"(project(":minecraft:api"))
    "outerMod"(project(":libs:cirrus:cirrus-common"))
    "outerMod"(project(":libs:libby:libby-core"))
    "outerMod"(project(":proto")) { isTransitive = false }
    "shippedMod"(project(":minecraft:platforms:fabric:distribution"))
    "runtimeLoadedLibraries"(project(":proto"))
    listOf("protobuf-java", "gson", "snakeyaml", "java-websocket", "lamp-common", "lamp-brigadier").forEach {
        compileOnly(catalog.library(it))
        testImplementation(catalog.library(it))
    }
    compileOnly(catalog.library("packetevents-api"))
    compileOnly(catalog.library("adventure-api"))
    testImplementation(platform(catalog.library("junit-bom")))
    testImplementation(catalog.library("junit-jupiter"))
    testImplementation(platform(catalog.library("mockito-bom")))
    testImplementation(catalog.library("mockito-core"))
    testRuntimeOnly(catalog.library("junit-platform-launcher"))
}

val adapterMetadata = tasks.register<WriteFabricAdapterMetadata>("fabricAdapterMetadata") {
    group = "build"
    description = "Writes the fabric.mod.json and mixin configuration of the Minecraft ${target.minecraft} adapter"
    adapterId = adapterModId
    modName = providers.gradleProperty("plugin.name")
    modVersion = project.version.toString()
    authors = providers.gradleProperty("plugin.author")
    url = providers.gradleProperty("plugin.url")
    this.minecraft = target.minecraft
    loader = loaderVersion
    java = target.java
    packetEvents = target.packetEvents
    packetEventsBreaks = target.packetEventsBreaks
    refmap = !target.unobfuscated
    sources.from(sourceSets.main.map { it.java.srcDirs })
    classes.from(sourceSets.main.get().output.classesDirs)
    outputDirectory = layout.buildDirectory.dir("generated/fabric-adapter-metadata")
}

sourceSets.main {
    resources.srcDir(adapterMetadata)
}

if (!target.unobfuscated) {
    loom.mixin.useLegacyMixinAp.set(true)
    loom.mixin.defaultRefmapName.set(FabricModLayout.refmap(adapterModId))
    loom.mixin.add(sourceSets.main.get(), FabricModLayout.refmap(adapterModId))
}

val shadowJar = tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName = adapterModId
    archiveClassifier = if (target.unobfuscated) "" else "dev"
    configurations = emptyList()
    FabricRelocations.ALL.forEach { relocation -> relocate(relocation.pattern, relocation.destination) }
    exclude("**/module-info.class")
}

tasks.jar {
    archiveClassifier = "plain"
}

val adapterJarFile: Provider<RegularFile> = if (target.unobfuscated) {
    shadowJar.flatMap { it.archiveFile }
} else {
    val remapJar = tasks.named<RemapJarTask>("remapJar") {
        inputFile.set(shadowJar.flatMap { it.archiveFile })
        archiveBaseName = adapterModId
        archiveClassifier = ""
    }
    remapJar.flatMap { it.archiveFile }
}

val minecraftServerLibraries = configurations.compileClasspath.map { classpath -> classpath.filter { it.isFile } }
val runtimeLoadedDestinations = PluginRelocations.SHARED_CLASS_LOADER.map(PackageRelocation::destination)

val verifyAdapterLinkage = tasks.register<VerifyPlatformLinkage>("verifyAdapterLinkage") {
    group = "verification"
    description = "Verifies that every class the shipped Minecraft ${target.minecraft} adapter reaches loads on Java ${target.java} and " +
        "links against the shipped Fabric mod and the libraries Minecraft ${target.minecraft} and Fabric provide"
    pluginJar = shadowJar.flatMap { it.archiveFile }
    runtimeLoadedLibraries.from(shippedModJar, runtimeLoadedLibraryFiles)
    report = layout.buildDirectory.file("verify-adapter-linkage/report.txt")
    pluginPackages.add(ModlPackages.ROOT)
    runtimeLoadedPackages.addAll(runtimeLoadedDestinations)
    platform(FabricModLayout.MOD_METADATA, javaVersion = target.java) {
        entrypointKey = FabricModLayout.ADAPTER_ENTRYPOINT_KEY
        serverLibraryPackages.addAll(FabricModLayout.SERVER_PROVIDED_PACKAGES)
        serverLibraries.from(minecraftServerLibraries)
    }
}

val verifyModLinkage = tasks.register<VerifyPlatformLinkage>("verifyModLinkage") {
    group = "verification"
    description = "Verifies that every class the shipped Fabric mod's server entrypoint reaches loads on Java ${target.java} and links " +
        "against the libraries Minecraft ${target.minecraft} and Fabric provide"
    pluginJar.fileProvider(shippedModJar.flatMap { it.elements }.map { it.single().asFile })
    runtimeLoadedLibraries.from(runtimeLoadedLibraryFiles)
    report = layout.buildDirectory.file("verify-mod-linkage/report.txt")
    pluginPackages.add(ModlPackages.ROOT)
    runtimeLoadedPackages.addAll(runtimeLoadedDestinations)
    platform(FabricModLayout.MOD_METADATA, javaVersion = target.java) {
        serverLibraryPackages.addAll(FabricModLayout.SERVER_PROVIDED_PACKAGES)
        serverLibraries.from(minecraftServerLibraries)
    }
}

tasks.check {
    dependsOn(verifyAdapterLinkage, verifyModLinkage)
}

tasks.assemble {
    dependsOn(adapterJarFile)
}

configurations.consumable("fabricAdapterElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.FABRIC_ADAPTER)
    }
    outgoing.artifact(adapterJarFile)
}
