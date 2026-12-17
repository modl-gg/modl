import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import gg.modl.build.ModlArtifacts
import gg.modl.build.ModlJavaExtension
import gg.modl.build.ModuleHost
import gg.modl.build.PackageRelocation
import gg.modl.build.PluginRelocations
import gg.modl.build.fabric.FabricModLayout
import gg.modl.build.fabric.WriteFabricAdapterMetadata
import gg.modl.build.library
import gg.modl.build.mods.AdapterLinkage
import gg.modl.build.mods.ModAdapterSources
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModTarget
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

val target = ModTarget.of(project)
val adapterModId = FabricModLayout.adapterId(project.name)
val fabricApi = "${catalog.library("fabric-api").get().module}:${catalogVersion(target.targetCatalogKey)}"
val minecraft = "${catalog.library("fabric-minecraft").get().module}:${target.minecraft}"
val loaderVersion = catalogVersion("fabric-loader")

pluginManager.apply(if (target.unobfuscated) "net.fabricmc.fabric-loom" else "net.fabricmc.fabric-loom-remap")
val loom = extensions.getByType<LoomGradleExtensionAPI>()
loom.serverOnlyMinecraftJar()
LoomGradleExtension.get(project).libraryProcessors.set(emptyList())

the<ModlJavaExtension>().apply {
    host = ModuleHost.FABRIC
    toolchain = ModlJavaExtension.serverJava(providers).map { maxOf(target.java, it) }
    release = target.java
    unmarkedPackages.add(FabricModLayout.MIXIN_PACKAGE)
}

val adapterSources = ModAdapterSources.of(project, target)

sourceSets.main {
    java.srcDir(adapterSources.directories(ModAdapterSources.JAVA))
    resources.srcDir(adapterSources.directories(ModAdapterSources.RESOURCES))
}

sourceSets.test {
    java.srcDir(adapterSources.directories(ModAdapterSources.TEST))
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

val linkage = AdapterLinkage.of(project, target)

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

    "outerMod"(project(ModLoader.FABRIC.modulePath(ModLoader.COMMON_MODULE)))
    "outerMod"(project(ModdedLayout.OUTER_PROJECT))
    "outerMod"(project(":minecraft:core"))
    "outerMod"(project(":minecraft:server-features"))
    "outerMod"(project(":minecraft:api"))
    "outerMod"(project(":libs:cirrus:cirrus-common"))
    "outerMod"(project(":libs:libby:libby-core"))
    "outerMod"(project(":proto")) { isTransitive = false }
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
    ModRelocations.ALL.forEach { relocation -> relocate(relocation.pattern, relocation.destination) }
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

val runtimeLoadedDestinations = PluginRelocations.SHARED_CLASS_LOADER.map(PackageRelocation::destination)

linkage.verify("verifyAdapterLinkage", "the shipped Minecraft ${target.minecraft} adapter, beside the shipped Fabric mod,",
    shadowJar.flatMap { it.archiveFile }, FabricModLayout.MOD_METADATA, FabricModLayout.SERVER_PROVIDED_PACKAGES,
    configure = {
        runtimeLoadedLibraries.from(linkage.shippedModJar, runtimeLoadedLibraryFiles)
        runtimeLoadedPackages.addAll(runtimeLoadedDestinations)
    }, platform = { entrypointKey = FabricModLayout.ADAPTER_ENTRYPOINT_KEY })

linkage.verify("verifyModLinkage", "the shipped Fabric mod's server entrypoint", layout.file(linkage.shippedModFile),
    FabricModLayout.MOD_METADATA, FabricModLayout.SERVER_PROVIDED_PACKAGES,
    configure = {
        runtimeLoadedLibraries.from(runtimeLoadedLibraryFiles)
        runtimeLoadedPackages.addAll(runtimeLoadedDestinations)
    })

tasks.assemble {
    dependsOn(adapterJarFile)
}

configurations.consumable("fabricAdapterElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.FABRIC_ADAPTER)
    }
    outgoing.artifact(adapterJarFile)
}
