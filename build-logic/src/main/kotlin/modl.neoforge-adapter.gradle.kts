import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import gg.modl.build.ModlArtifacts
import gg.modl.build.ModlJavaExtension
import gg.modl.build.ModuleHost
import gg.modl.build.ShadedLibrary
import gg.modl.build.VerifyPlatformLinkage
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.mods.ModAdapterExtension
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModTarget
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.neoforge.NeoForgeModLayout
import gg.modl.build.neoforge.WriteNeoForgeAdapterMixins
import gg.modl.build.versionCatalog
import net.ltgt.gradle.errorprone.errorprone
import net.neoforged.moddevgradle.dsl.NeoForgeExtension

plugins {
    id("modl.java")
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
extensions.getByType<NeoForgeExtension>().enable {
    version = neoForgeVersion
    setDisableRecompilation(true)
}

val modlAdapter = extensions.create<ModAdapterExtension>(ModAdapterExtension.NAME).apply {
    families.convention(emptyList())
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

val loaderRoot = layout.projectDirectory.dir("..")

sourceSets.main {
    java.srcDir(loaderRoot.dir("shared/java"))
    java.srcDir(modlAdapter.families.map { names -> names.map { loaderRoot.dir("families/$it/java") } })
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone.excludedPaths = ".*/build/generated/.*|.*/${NeoForgeModLayout.MIXIN_SOURCE_PACKAGE.replace('.', '/')}/.*"
}

val modl = ModlClasspath.compile(project, target.lowestJava)
sourceSets.main {
    compileClasspath += files(modl.classpath)
}

configurations.compileClasspath {
    ModlClasspath.ANNOTATIONS.forEach(::exclude)
}

dependencies {
    ModlClasspath.DEPENDENCIES(project(ModLoader.NEOFORGE.modulePath(ModLoader.COMMON_MODULE)))
    ModlClasspath.DEPENDENCIES(project(":minecraft:core"))
    ModlClasspath.DEPENDENCIES(project(":minecraft:api"))
    ShadedLibrary.entries.forEach { ModlClasspath.DEPENDENCIES(catalog.library(it.catalogAlias)) }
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
    relocate(NeoForgeModLayout.ADAPTER_SOURCE_PACKAGE, NeoForgeModLayout.relocated(NeoForgeModLayout.ADAPTER_SOURCE_PACKAGE, adapterProject))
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

fun linkage(name: String, entryPoint: String, reached: String) = tasks.register<VerifyPlatformLinkage>(name) {
    group = "verification"
    description = "Verifies that every class $reached reaches in the shipped NeoForge mod loads on Java ${target.java} and links " +
        "against the libraries Minecraft ${target.minecraft} and NeoForge $neoForgeVersion provide"
    pluginJar.fileProvider(shippedModFile)
    report = layout.buildDirectory.file("$name/report.txt")
    platform(NeoForgeModLayout.MOD_METADATA, javaVersion = target.java) {
        this.entryPoint = entryPoint
        serverLibraryPackages.addAll(NeoForgeModLayout.SERVER_PROVIDED_PACKAGES)
        serverLibraries.from(gameLibraries)
    }
}

val verifyAdapterLinkage = linkage("verifyAdapterLinkage", NeoForgeModLayout.adapterClass(adapterProject), "the Minecraft ${target.minecraft} adapter")
val verifyModLinkage = linkage("verifyModLinkage", NeoForgeModLayout.MOD_CLASS, "the mod class")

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
