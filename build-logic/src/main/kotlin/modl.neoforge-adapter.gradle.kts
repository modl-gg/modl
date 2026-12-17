import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import gg.modl.build.ModlArtifacts
import gg.modl.build.ModlJavaExtension
import gg.modl.build.ModuleHost
import gg.modl.build.VerifyPlatformLinkage
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.mods.ModAdapterSources
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModTarget
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.mods.ModsTomlDialect
import gg.modl.build.mods.UnpackModLibraries
import gg.modl.build.mods.WriteModsToml
import gg.modl.build.neoforge.NeoForgeModLayout
import gg.modl.build.neoforge.WriteNeoForgeAdapterMixins
import gg.modl.build.versionCatalog
import net.ltgt.gradle.errorprone.errorprone
import net.neoforged.moddevgradle.dsl.NeoForgeExtension

plugins {
    id("modl.java")
    id("modl.mockito-agent")
    id("com.gradleup.shadow")
}

group = "gg.modl"

val catalog = versionCatalog
val target = ModTarget.of(project)
val adapterProject = target.projectName
val neoForgeVersion = catalog.findVersion(target.targetCatalogKey).orElseThrow {
    GradleException("Missing version ${target.targetCatalogKey} in gradle/libs.versions.toml")
}.requiredVersion

pluginManager.apply("net.neoforged.moddev")
extensions.getByType<NeoForgeExtension>().apply {
    enable {
        version = neoForgeVersion
        setDisableRecompilation(true)
    }
}

the<ModlJavaExtension>().apply {
    host = ModuleHost.NEOFORGE
    toolchain = ModlJavaExtension.serverJava(providers).map { maxOf(target.java, it) }
    release = target.lowestJava
    unmarkedPackages.add(NeoForgeModLayout.MIXIN_SOURCE_PACKAGE)
}

listOf(JavaPlugin.COMPILE_CLASSPATH_CONFIGURATION_NAME, JavaPlugin.RUNTIME_CLASSPATH_CONFIGURATION_NAME).forEach { name ->
    configurations.named(name) {
        attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, target.java)
    }
}

val adapterSources = ModAdapterSources.of(project, target)

sourceSets.main {
    java.srcDir(adapterSources.directories(ModAdapterSources.JAVA))
    resources.srcDir(adapterSources.directories(ModAdapterSources.RESOURCES))
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone.excludedPaths = ".*/build/generated/.*|.*/${NeoForgeModLayout.MIXIN_SOURCE_PACKAGE.replace('.', '/')}/.*"
}

val modl = ModlClasspath.compile(project, target.lowestJava)
sourceSets.main {
    compileClasspath += files(modl.classpath)
}

val testModsToml = tasks.register<WriteModsToml>("testModsToml") {
    group = "build"
    description = "Writes the mods.toml that lets FML load the adapter classes as a mod while the tests run"
    dialect = ModsTomlDialect.NEOFORGE
    metadataPath = NeoForgeModLayout.MOD_METADATA
    loaderVersion = NeoForgeModLayout.ANY_LOADER_VERSION
    modId = NeoForgeModLayout.TEST_MOD_ID
    modName = NeoForgeModLayout.TEST_MOD_ID
    modVersion = project.version.toString()
    modDescription = NeoForgeModLayout.TEST_MOD_ID
    authors = providers.gradleProperty("plugin.author")
    url = providers.gradleProperty("plugin.url")
    dependencies = emptyList()
    outputDirectory = layout.buildDirectory.dir("generated/test-mods-toml")
}

val testModLibraries = tasks.register<UnpackModLibraries>("testModLibraries") {
    group = "build"
    description = "Unpacks the libraries the mod jar bundles into the tested mod, so FML loads them in the game layer like the shipped jar"
    libraries.from(UnpackModLibraries.librariesBesides(modl.classpath, configurations.testRuntimeClasspath))
    excludedClasses.add(NeoForgeModLayout.MOD_CLASS)
    outputDirectory = layout.buildDirectory.dir("test-mod-libraries")
}

val testLibraries = sourceSets.create("testLibraries") {
    output.dir(testModLibraries)
}

sourceSets.test {
    resources.srcDir(testModsToml)
    java.srcDir(adapterSources.directories(ModAdapterSources.TEST))
    compileClasspath += files(modl.classpath)
    runtimeClasspath += testLibraries.output
}

if (target.release.major >= NeoForgeModLayout.FIRST_MAJOR_VALIDATING_DEV_COMPONENTS) {
    tasks.test {
        useJUnitPlatform {
            excludeTags(NeoForgeModLayout.STAND_IN_ITEM_TAGS_TEST_TAG)
        }
    }
}

extensions.getByType<NeoForgeExtension>().apply {
    val adapterMod = mods.create(NeoForgeModLayout.TEST_MOD_ID) {
        sourceSet(sourceSets.main.get())
        sourceSet(sourceSets.test.get())
        sourceSet(testLibraries)
    }
    unitTest {
        enable()
        testedMod = adapterMod
    }
}

listOf(configurations.compileClasspath, configurations.testCompileClasspath).forEach { classpath ->
    classpath {
        ModlClasspath.ANNOTATIONS.forEach(::exclude)
    }
}

dependencies {
    ModlClasspath.DEPENDENCIES(project(ModLoader.NEOFORGE.modulePath(ModLoader.COMMON_MODULE)))
    ModlClasspath.ADAPTER_PROJECTS.forEach { ModlClasspath.DEPENDENCIES(project(it)) }
    ModlClasspath.ADAPTER_LIBRARIES.forEach { ModlClasspath.DEPENDENCIES(catalog.library(it)) }
    testImplementation(platform(catalog.library("junit-bom")))
    testImplementation(catalog.library("junit-jupiter"))
    testImplementation(platform(catalog.library("mockito-bom")))
    testImplementation(catalog.library("mockito-core"))
    testRuntimeOnly(catalog.library("junit-platform-launcher"))
    testRuntimeOnly(catalog.library("mixinextras-common"))
}

val adapterMixins = tasks.register<WriteNeoForgeAdapterMixins>("neoforgeAdapterMixins") {
    group = "build"
    description = "Writes the mixin configuration and mixin list of the Minecraft ${target.minecraft} adapter"
    adapterId = adapterProject
    java = target.lowestJava
    sources.from(sourceSets.main.map { it.java.srcDirs })
    outputDirectory = layout.buildDirectory.dir("generated/neoforge-adapter-mixins")
}

sourceSets.main {
    resources.srcDir(adapterMixins)
}

val shadowJar = tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName = "modl-neoforge-$adapterProject"
    archiveClassifier = ""
    configurations = emptyList()
    NeoForgeModLayout.ADAPTER_SOURCE_PACKAGES.forEach { relocate(it, NeoForgeModLayout.relocated(it, adapterProject)) }
    ModRelocations.ALL.forEach { relocation -> relocate(relocation.pattern, relocation.destination) }
    exclude("**/module-info.class")
}

tasks.jar {
    archiveClassifier = "plain"
}

val shippedMod = configurations.dependencyScope("shippedMod")
val shippedModJar = configurations.resolvable("shippedModJar") {
    extendsFrom(shippedMod.get())
    isTransitive = false
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
}

dependencies {
    "shippedMod"(project(ModLoader.NEOFORGE.distributionPath))
}

val gameLibraries = configurations.compileClasspath.map { classpath -> classpath.filter { it.isFile } }
val shippedModFile = shippedModJar.flatMap { it.elements }.map { it.single().asFile }

fun linkage(name: String, entryPoint: String, reached: String, gates: Set<String> = emptySet()) = tasks.register<VerifyPlatformLinkage>(name) {
    group = "verification"
    description = "Verifies that every class $reached reaches in the shipped NeoForge mod loads on Java ${target.java} and links " +
        "against the libraries Minecraft ${target.minecraft} and NeoForge $neoForgeVersion provide"
    pluginJar.fileProvider(shippedModFile)
    report = layout.buildDirectory.file("$name/report.txt")
    platform(NeoForgeModLayout.MOD_METADATA, javaVersion = target.java) {
        this.entryPoint = entryPoint
        runtimeGates.addAll(gates)
        serverLibraryPackages.addAll(NeoForgeModLayout.SERVER_PROVIDED_PACKAGES)
        serverLibraries.from(gameLibraries)
    }
}

val verifyAdapterLinkage = linkage("verifyAdapterLinkage", NeoForgeModLayout.adapterClass(adapterProject), "the Minecraft ${target.minecraft} adapter")
val verifyModLinkage = linkage("verifyModLinkage", NeoForgeModLayout.MOD_CLASS, "the mod class", setOf(NeoForgeModLayout.ADAPTERS_CLASS))

tasks.check {
    dependsOn(verifyAdapterLinkage, verifyModLinkage)
}

tasks.assemble {
    dependsOn(shadowJar)
}

configurations.consumable("neoforgeAdapterElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.NEOFORGE_ADAPTER)
    }
    outgoing.artifact(shadowJar)
}
