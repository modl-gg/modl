import gg.modl.build.ModlArtifacts
import gg.modl.build.ModlJavaExtension
import gg.modl.build.ModuleHost
import gg.modl.build.VerifyPlatformLinkage
import gg.modl.build.forge.ForgeModLayout
import gg.modl.build.forge.WriteForgeMixinConfig
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.mods.ModAdapterSources
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModTarget
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.mods.WriteJavaConstants
import gg.modl.build.versionCatalog
import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import net.ltgt.gradle.errorprone.errorprone
import net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeExtension
import net.neoforged.moddevgradle.legacyforge.dsl.MixinExtension

plugins {
    id("modl.java")
    id("modl.mockito-agent")
}

group = "gg.modl"

val catalog = versionCatalog
val target = ModTarget.of(project)
val forgeBuild = catalog.findVersion(target.targetCatalogKey).orElseThrow {
    GradleException("Missing version ${target.targetCatalogKey} in gradle/libs.versions.toml")
}.requiredVersion

pluginManager.apply("net.neoforged.moddev.legacyforge")
extensions.getByType<LegacyForgeExtension>().apply {
    enable {
        forgeVersion = forgeBuild
        setDisableRecompilation(true)
    }
    addModdingDependenciesTo(sourceSets.test.get())
}

the<ModlJavaExtension>().apply {
    host = ModuleHost.FORGE
    toolchain = ModlJavaExtension.serverJava(providers).map { maxOf(target.java, it) }
    release = target.java
    unmarkedPackages.add(ForgeModLayout.MIXIN_PACKAGE)
}

val adapterSources = ModAdapterSources.of(project, target)

val modIds = tasks.register<WriteJavaConstants>("forgeModIds") {
    group = "build"
    description = "Writes the mod ids the Forge mod names"
    className = ForgeModLayout.MOD_IDS_CLASS
    constants = providers.gradleProperty("plugin.id").map(ForgeModLayout::modIds)
    outputDirectory = layout.buildDirectory.dir("generated/forge-mod-ids")
}

sourceSets.main {
    java.srcDir(adapterSources.directories(ModAdapterSources.JAVA))
    java.srcDir(modIds)
    resources.srcDir(adapterSources.directories(ModAdapterSources.RESOURCES))
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone.excludedPaths = ".*/build/generated/.*|.*/${ForgeModLayout.MIXIN_PACKAGE.replace('.', '/')}/.*"
    options.errorprone.disable(*ForgeModLayout.CHECKS_UNSOUND_ON_OBFUSCATED_PARAMETERS.toTypedArray())
}

val modl = ModlClasspath.compile(project, target.java)
sourceSets.main {
    compileClasspath += files(modl.classpath)
}

sourceSets.test {
    java.srcDir(adapterSources.directories(ModAdapterSources.TEST))
    compileClasspath += files(modl.classpath)
    runtimeClasspath += files(modl.classpath)
}

listOf(configurations.compileClasspath, configurations.testCompileClasspath).forEach { classpath ->
    classpath {
        ModlClasspath.ANNOTATIONS.forEach(::exclude)
    }
}

dependencies {
    ModlClasspath.ADAPTER_PROJECTS.forEach { ModlClasspath.DEPENDENCIES(project(it)) }
    ModlClasspath.ADAPTER_LIBRARIES.forEach { ModlClasspath.DEPENDENCIES(catalog.library(it)) }
    compileOnly(catalog.library("mixinextras-common"))
    annotationProcessor(catalog.library("mixinextras-common"))
    annotationProcessor(catalog.library("mixin-processor"))
    listOf("asm", "asm-tree", "asm-commons", "asm-util", "asm-analysis", "gson", "guava").forEach { annotationProcessor(catalog.library(it)) }
    "jarJar"(catalog.library("mixinextras-forge"))
    testImplementation(platform(catalog.library("junit-bom")))
    testImplementation(catalog.library("junit-jupiter"))
    testImplementation(platform(catalog.library("mockito-bom")))
    testImplementation(catalog.library("mockito-core"))
    testRuntimeOnly(catalog.library("junit-platform-launcher"))
    testImplementation(catalog.library("mixinextras-common"))
}

val mixins = extensions.getByType<MixinExtension>()
mixins.add(sourceSets.main.get(), ForgeModLayout.REFMAP)
mixins.config(ForgeModLayout.MIXIN_CONFIG)

val mixinConfig = tasks.register<WriteForgeMixinConfig>("forgeMixinConfig") {
    group = "build"
    description = "Writes the mixin configuration of the Forge mod"
    java = target.java
    sources.from(adapterSources.directories(ModAdapterSources.JAVA))
    outputDirectory = layout.buildDirectory.dir("generated/forge-mixin-config")
}

sourceSets.main {
    resources.srcDir(mixinConfig)
}

val reobfJar = tasks.named<Jar>("reobfJar")

val shippedMod = configurations.dependencyScope("shippedMod")
val shippedModJar = configurations.resolvable("shippedModJar") {
    extendsFrom(shippedMod.get())
    isTransitive = false
    attributes {
        modlArtifact(objects, ModlArtifacts.RELEASE_JAR)
    }
}

dependencies {
    "shippedMod"(project(ModLoader.FORGE.distributionPath))
}

val linkageJar = tasks.register<ShadowJar>("linkageJar") {
    group = "build"
    description = "Relocates the Forge mod's own classes like the shipped jar, before reobfuscation, for the linkage check"
    from(sourceSets.main.map { it.output })
    archiveClassifier = "linkage"
    configurations = emptyList()
    ModRelocations.ALL.forEach { relocation -> relocate(relocation.pattern, relocation.destination) }
}

val gameLibraries = configurations.compileClasspath.map { classpath -> classpath.filter { it.isFile } }

val verifyModLinkage = tasks.register<VerifyPlatformLinkage>("verifyModLinkage") {
    group = "verification"
    description = "Verifies that every class the Forge mod reaches loads on Java ${target.java} and links against the libraries " +
        "Minecraft ${target.minecraft} and Forge $forgeBuild provide, reading the mod's own relocated classes before reobfuscation"
    pluginJar = linkageJar.flatMap { it.archiveFile }
    runtimeLoadedLibraries.from(shippedModJar)
    report = layout.buildDirectory.file("verify-mod-linkage/report.txt")
    platform(ForgeModLayout.MOD_METADATA, javaVersion = target.java) {
        entryPoint = ForgeModLayout.MOD_CLASS
        serverLibraryPackages.addAll(ForgeModLayout.SERVER_PROVIDED_PACKAGES)
        serverLibraries.from(gameLibraries)
    }
}

tasks.check {
    dependsOn(verifyModLinkage)
}

tasks.assemble {
    dependsOn(reobfJar)
}

configurations.consumable("forgeAdapterElements") {
    attributes {
        modlArtifact(objects, ModlArtifacts.FORGE_ADAPTER)
    }
    outgoing.artifact(reobfJar)
}
