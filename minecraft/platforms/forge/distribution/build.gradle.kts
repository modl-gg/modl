import gg.modl.build.DistributionJarLayout
import gg.modl.build.ModlArtifacts
import gg.modl.build.ModuleHost
import gg.modl.build.PluginJarContents
import gg.modl.build.ShadedLibrary
import gg.modl.build.VerifyArchiveSize
import gg.modl.build.WriteEmbeddedPayloadPin
import gg.modl.build.forge.ForgeModLayout
import gg.modl.build.forge.VerifyForgeMod
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.mods.ModdedLayout
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModTargets
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.ModsTomlDependency
import gg.modl.build.mods.ModsTomlDialect
import gg.modl.build.mods.WriteModsToml
import gg.modl.build.versionCatalog

plugins {
    id("modl.java")
    id("com.gradleup.shadow")
}

group = "gg.modl.forge"

java {
    disableAutoTargetJvm()
}

val forgeTarget = ModTargets.read(providers, layout.settingsDirectory, ModLoader.FORGE).single()
val forgeVersion = versionCatalog.findVersion(ModLoader.FORGE.targetCatalogKey(forgeTarget)).get().requiredVersion
val mixinExtras = versionCatalog.library("mixinextras-forge").get().module

val adapter = configurations.dependencyScope("adapter")
val adapterJarFiles = configurations.resolvable("adapterJarFiles") {
    extendsFrom(adapter.get())
    isTransitive = false
    attributes {
        modlArtifact(objects, ModlArtifacts.FORGE_ADAPTER)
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
    implementation(project(ModdedLayout.OUTER_PROJECT))
    implementation(project(":minecraft:core"))
    implementation(project(":minecraft:server-features"))
    implementation(project(":libs:cirrus:cirrus-common"))
    implementation(project(":libs:libby:libby-core"))
    implementation(project(":proto"))
    ShadedLibrary.entries.forEach { implementation(versionCatalog.library(it.catalogAlias)) }
    "adapter"(project(forgeTarget.projectPath))
    "embeddedServer"(project(":backend"))
}

configurations.runtimeClasspath {
    ModlClasspath.excludeLoaderProvided(this)
}

val modsToml = tasks.register<WriteModsToml>("forgeModsToml") {
    group = "build"
    description = "Writes the mods.toml and pack.mcmeta of the Forge mod"
    dialect = ModsTomlDialect.FORGE
    metadataPath = ForgeModLayout.MOD_METADATA
    loaderVersion = ForgeModLayout.LOADER_VERSION_RANGE
    modId = providers.gradleProperty("plugin.id")
    modName = providers.gradleProperty("plugin.name")
    modVersion = project.version.toString()
    modDescription = providers.gradleProperty("plugin.description")
    authors = providers.gradleProperty("plugin.author")
    url = providers.gradleProperty("plugin.url")
    dependencies = listOf(
        ModsTomlDependency(ForgeModLayout.LOADER_MOD, required = true, versionRange = "[${forgeVersion.substringAfter('-')},)"),
        ModsTomlDependency(ForgeModLayout.MINECRAFT_MOD, required = true, versionRange = ModsToml.exactVersions(listOf(forgeTarget.minecraft))),
    )
    outputDirectory = layout.buildDirectory.dir("generated/forge-mods-toml")
}

val embeddedPayloadPin = tasks.register<WriteEmbeddedPayloadPin>("embeddedPayloadPin") {
    group = "build"
    description = "Pins the SHA-256 and size of the embedded server payload the mod downloads on its first embedded start"
    payload.from(embeddedServerPayload)
    payloadVersion = project.version.toString()
    outputDirectory = layout.buildDirectory.dir("embedded-payload-pin")
}

tasks.shadowJar {
    archiveBaseName = ForgeModLayout.ARCHIVE_NAME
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
        attributes(
            ForgeModLayout.MIXIN_CONFIGS_ATTRIBUTE to ForgeModLayout.MIXIN_CONFIG,
            "Automatic-Module-Name" to ForgeModLayout.MODULE_NAME,
            "Implementation-Version" to project.version.toString(),
        )
    }
}

val modJarFile = tasks.shadowJar.flatMap { it.archiveFile }

val verifyForgeMod = tasks.register<VerifyForgeMod>("verifyForgeMod") {
    group = "verification"
    description = "Verifies the Forge mod jar against the modules it packs: its metadata, mixins, nested MixinExtras, the payload pin, " +
        "the shaded libraries, license texts, and the module packages"
    distributionJar = modJarFile
    payload.from(embeddedServerPayload)
    packs(configurations.runtimeClasspath.get())
    hosts = setOf(ModuleHost.FORGE)
    expectedVersion = project.version.toString()
    runtimeLoaded = emptyList()
    shaded = ModRelocations.ALL
    shadedLibraries = ShadedLibrary.entries.toSet()
    modId = providers.gradleProperty("plugin.id")
    minecraft = forgeTarget.minecraft
    java = forgeTarget.java
    nestedModules = setOf("${mixinExtras.group}:${mixinExtras.name}")
    report = layout.buildDirectory.file("verify-forge-mod/report.txt")
}

val verifyModJarSize = tasks.register<VerifyArchiveSize>("verifyModJarSize") {
    group = "verification"
    description = "Fails when the Forge mod jar grows past its size budget; hosting panels limit uploads"
    archive.set(modJarFile)
    maximumBytes = PluginJarContents.UPLOAD_BUDGET_BYTES
    report = layout.buildDirectory.file("verify-mod-jar-size/report.txt")
}

tasks.shadowJar {
    finalizedBy(verifyForgeMod, verifyModJarSize)
}

tasks.check {
    dependsOn(verifyForgeMod, verifyModJarSize)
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
