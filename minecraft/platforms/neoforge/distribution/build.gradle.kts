import gg.modl.build.DistributionJarLayout
import gg.modl.build.ModlArtifacts
import gg.modl.build.ModuleHost
import gg.modl.build.PluginJarContents
import gg.modl.build.ShadedLibrary
import gg.modl.build.VerifyArchiveSize
import gg.modl.build.WriteEmbeddedPayloadPin
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModTargets
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.mods.ModsTomlDependency
import gg.modl.build.mods.ModsTomlDialect
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.WriteModsToml
import gg.modl.build.neoforge.NeoForgeModJarCheck
import gg.modl.build.neoforge.NeoForgeModLayout
import gg.modl.build.neoforge.VerifyNeoForgeMod
import gg.modl.build.versionCatalog

plugins {
    id("modl.java")
    id("com.gradleup.shadow")
}

group = "gg.modl.neoforge"

java {
    disableAutoTargetJvm()
}

val neoForgeTargets = ModTargets.read(providers, layout.settingsDirectory, ModLoader.NEOFORGE)
val lowestJava = neoForgeTargets.minOf { it.java }
val adapterChecks = neoForgeTargets.map { NeoForgeModJarCheck.Adapter(it.projectName, it.minecraft) }
val lowestNeoForge = versionCatalog.findVersion(ModLoader.NEOFORGE.targetCatalogKey(neoForgeTargets.first())).get().requiredVersion

val adapters = configurations.dependencyScope("adapters")
val adapterJarFiles = configurations.resolvable("adapterJarFiles") {
    extendsFrom(adapters.get())
    isTransitive = false
    attributes {
        modlArtifact(objects, ModlArtifacts.NEOFORGE_ADAPTER)
    }
}

val noRuntimeLoadedLibraries = configurations.resolvable("noRuntimeLoadedLibraries")

val embeddedServer = configurations.dependencyScope("embeddedServer")
val embeddedServerPayload = configurations.resolvable("embeddedServerPayload") {
    extendsFrom(embeddedServer.get())
    attributes {
        modlArtifact(objects, ModlArtifacts.EMBEDDED_SERVER)
    }
}

dependencies {
    implementation(project(ModLoader.NEOFORGE.modulePath(ModLoader.COMMON_MODULE)))
    implementation(project(ModdedLayout.OUTER_PROJECT))
    implementation(project(":minecraft:core"))
    implementation(project(":minecraft:server-features"))
    implementation(project(":libs:cirrus:cirrus-common"))
    implementation(project(":libs:libby:libby-core"))
    implementation(project(":proto"))
    ShadedLibrary.entries.forEach { implementation(versionCatalog.library(it.catalogAlias)) }
    neoForgeTargets.forEach { "adapters"(project(it.projectPath)) }
    "embeddedServer"(project(":backend"))
}

configurations.runtimeClasspath {
    ModlClasspath.excludeLoaderProvided(this)
}

val modsToml = tasks.register<WriteModsToml>("neoforgeModsToml") {
    group = "build"
    description = "Writes the neoforge.mods.toml that names the mixin configuration of every Minecraft adapter"
    dialect = ModsTomlDialect.NEOFORGE
    metadataPath = NeoForgeModLayout.MOD_METADATA
    loaderVersion = "[${libs.versions.neoforge.fml.oldest.get().substringBefore('.')},)"
    modId = providers.gradleProperty("plugin.id")
    modName = providers.gradleProperty("plugin.name")
    modVersion = project.version.toString()
    modDescription = providers.gradleProperty("plugin.description")
    authors = providers.gradleProperty("plugin.author")
    url = providers.gradleProperty("plugin.url")
    mixinConfigs = neoForgeTargets.map { NeoForgeModLayout.mixinConfig(it.projectName) }
    dependencies = listOf(
        ModsTomlDependency(NeoForgeModLayout.LOADER_MOD, required = true, versionRange = "[$lowestNeoForge,)"),
        ModsTomlDependency(NeoForgeModLayout.MINECRAFT_MOD, required = true, versionRange = ModsToml.exactVersions(neoForgeTargets.map { it.minecraft })),
    )
    outputDirectory = layout.buildDirectory.dir("generated/neoforge-mods-toml")
}

val embeddedPayloadPin = tasks.register<WriteEmbeddedPayloadPin>("embeddedPayloadPin") {
    group = "build"
    description = "Pins the SHA-256 and size of the embedded server payload the mod downloads on its first embedded start"
    payload.from(embeddedServerPayload)
    payloadVersion = project.version.toString()
    outputDirectory = layout.buildDirectory.dir("embedded-payload-pin")
}

tasks.shadowJar {
    archiveBaseName = NeoForgeModLayout.ARCHIVE_NAME
    archiveClassifier = ""
    configurations = listOf(project.configurations.runtimeClasspath.get(), adapterJarFiles.get())
    DistributionJarLayout.pack(
        this,
        layout.settingsDirectory,
        ModRelocations.ALL,
        embeddedPayloadPin.flatMap { it.outputDirectory },
        project.configurations.runtimeClasspath.get(),
        noRuntimeLoadedLibraries.get(),
    )
    from(modsToml)
    mergeServiceFiles()
    addMultiReleaseAttribute = false
    manifest {
        attributes("Automatic-Module-Name" to NeoForgeModLayout.MODULE_NAME, "Implementation-Version" to project.version.toString())
    }
}

val modJarFile = tasks.shadowJar.flatMap { it.archiveFile }

val verifyNeoForgeMod = tasks.register<VerifyNeoForgeMod>("verifyNeoForgeMod") {
    group = "verification"
    description = "Verifies the NeoForge mod jar against the modules it packs: its metadata, the Minecraft adapters and their mixins, " +
        "the payload pin, the shaded libraries, license texts, and the module packages"
    distributionJar = modJarFile
    payload.from(embeddedServerPayload)
    packs(configurations.runtimeClasspath.get())
    hosts = setOf(ModuleHost.NEOFORGE)
    expectedVersion = project.version.toString()
    runtimeLoaded = emptyList()
    shaded = ModRelocations.ALL
    shadedLibraries = ShadedLibrary.entries.toSet()
    modId = providers.gradleProperty("plugin.id")
    this.adapters = adapterChecks
    java = lowestJava
    report = layout.buildDirectory.file("verify-neoforge-mod/report.txt")
}

val verifyModJarSize = tasks.register<VerifyArchiveSize>("verifyModJarSize") {
    group = "verification"
    description = "Fails when the NeoForge mod jar grows past its size budget; hosting panels limit uploads"
    archive.set(modJarFile)
    maximumBytes = PluginJarContents.UPLOAD_BUDGET_BYTES
    report = layout.buildDirectory.file("verify-mod-jar-size/report.txt")
}

tasks.shadowJar {
    finalizedBy(verifyNeoForgeMod, verifyModJarSize)
}

tasks.check {
    dependsOn(verifyNeoForgeMod, verifyModJarSize)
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
