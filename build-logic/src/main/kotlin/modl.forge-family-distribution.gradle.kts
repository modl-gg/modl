import gg.modl.build.jar.DistributionJarLayout
import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.jar.PluginJarContents
import gg.modl.build.jar.ShadedLibrary
import gg.modl.build.jar.VerifyArchiveSize
import gg.modl.build.payload.WriteEmbeddedPayloadPin
import gg.modl.build.version.library
import gg.modl.build.forgefamily.ForgeFamilyLoader
import gg.modl.build.forgefamily.VerifyForgeFamilyMod
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.mods.ModAdapter
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModRequirements
import gg.modl.build.mods.ModTargets
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.mods.ModsToml
import gg.modl.build.mods.ModsTomlDependency
import gg.modl.build.mods.VoiceChatPluginCheck
import gg.modl.build.mods.WriteModsToml
import gg.modl.build.requirements.WritePluginRequirements
import gg.modl.build.version.version
import gg.modl.build.version.versionCatalog

plugins {
    id("modl.java")
    id("com.gradleup.shadow")
}

val family = ForgeFamilyLoader.of(project.path)
val mod = family.mod
val modLoader = family.loader
val catalog = versionCatalog

group = "gg.modl.${modLoader.id}"

java {
    disableAutoTargetJvm()
}

val targets = ModTargets.read(providers, layout.settingsDirectory, modLoader)
val modAdapters = targets.map { ModAdapter(it.projectName, it.minecraft, it.java) }
val lowestJava = targets.minOf { it.java }
val loaderMinimums = targets.associateWith { mod.loaderMinimum(catalog.version(modLoader.targetCatalogKey(it))) }

val adapterProjects = configurations.dependencyScope("adapters")
val adapterJarFiles = configurations.resolvable("adapterJarFiles") {
    extendsFrom(adapterProjects.get())
    isTransitive = false
    attributes {
        modlArtifact(objects, mod.adapterArtifact)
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
    modLoader.outerModules.forEach { implementation(project(modLoader.modulePath(it))) }
    ModlClasspath.ADAPTER_PROJECTS.forEach { implementation(project(it)) }
    ModlClasspath.MOD_LIBRARIES.forEach { implementation(catalog.library(it)) }
    targets.forEach { "adapters"(project(it.projectPath)) }
    "embeddedServer"(project(":backend"))
}

configurations.runtimeClasspath {
    ModlClasspath.excludeLoaderProvided(this)
}

val modsToml = tasks.register<WriteModsToml>("${modLoader.id}ModsToml") {
    group = "build"
    description = "Writes the ${mod.metadataPath} of the ${modLoader.displayName} mod"
    dialect = mod.dialect
    metadataPath = mod.metadataPath
    loaderVersion = mod.loaderVersionRange(catalog)
    modId = providers.gradleProperty("plugin.id")
    modName = providers.gradleProperty("plugin.name")
    modVersion = project.version.toString()
    modDescription = providers.gradleProperty("plugin.description")
    authors = providers.gradleProperty("plugin.author")
    url = providers.gradleProperty("plugin.url")
    mixinConfigs = mod.mixinConfigs(modAdapters)
    dependencies = listOf(
        ModsTomlDependency(mod.loaderMod, required = true, versionRange = ModsToml.fromEachMinimum(loaderMinimums.values.toList())),
        ModsTomlDependency(mod.minecraftMod, required = true, versionRange = ModsToml.exactVersions(modAdapters.map(ModAdapter::minecraft))),
    ) + VoiceChatPluginCheck.dependencies()
    outputDirectory = layout.buildDirectory.dir("generated/${modLoader.id}-mods-toml")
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
    requirements = ModRequirements.of(targets, mod.loaderMod, loaderMinimums::getValue)
    outputDirectory = layout.buildDirectory.dir("plugin-requirements")
}

tasks.shadowJar {
    archiveBaseName = modLoader.archiveName
    archiveClassifier = ""
    configurations = listOf(project.configurations.runtimeClasspath.get(), adapterJarFiles.get())
    DistributionJarLayout.pack(
        this,
        layout.settingsDirectory,
        ModRelocations.ALL,
        embeddedPayloadPin.flatMap { it.outputDirectory },
        pluginRequirements.flatMap { it.outputDirectory },
        project.configurations.runtimeClasspath.get(),
        noRuntimeLoadedLibraries.get(),
    )
    from(modsToml)
    mergeServiceFiles()
    addMultiReleaseAttribute = false
    manifest {
        attributes(mod.manifestAttributes() + mapOf("Automatic-Module-Name" to mod.moduleName, "Implementation-Version" to project.version.toString()))
    }
}

val modJarFile = tasks.shadowJar.flatMap { it.archiveFile }

val verifyMod = tasks.register<VerifyForgeFamilyMod>("verify${modLoader.displayName}Mod") {
    group = "verification"
    description = "Verifies the ${modLoader.displayName} mod jar against the modules it packs: its metadata, the Minecraft adapters and their " +
        "mixins, the payload pin, the shaded libraries, license texts, and the module packages"
    distributionJar = modJarFile
    payload.from(embeddedServerPayload)
    packs(configurations.runtimeClasspath.get())
    hosts = setOf(mod.host)
    expectedVersion = project.version.toString()
    runtimeLoaded = emptyList()
    shaded = ModRelocations.ALL
    shadedLibraries = ShadedLibrary.entries.toSet()
    loader = family
    modId = providers.gradleProperty("plugin.id")
    adapters = modAdapters
    java = lowestJava
    nestedModules = mod.nestedModules(catalog)
    report = layout.buildDirectory.file("verify-${modLoader.id}-mod/report.txt")
}

val verifyModJarSize = tasks.register<VerifyArchiveSize>("verifyModJarSize") {
    group = "verification"
    description = "Fails when the ${modLoader.displayName} mod jar grows past its size budget; hosting panels limit uploads"
    archive.set(modJarFile)
    maximumBytes = PluginJarContents.UPLOAD_BUDGET_BYTES
    report = layout.buildDirectory.file("verify-mod-jar-size/report.txt")
}

tasks.shadowJar {
    finalizedBy(verifyMod, verifyModJarSize)
}

tasks.check {
    dependsOn(verifyMod, verifyModJarSize)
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
