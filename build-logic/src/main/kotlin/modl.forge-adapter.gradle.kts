import gg.modl.build.ModlArtifacts
import gg.modl.build.ModlJavaExtension
import gg.modl.build.ModuleHost
import gg.modl.build.ShadedLibrary
import gg.modl.build.VerifyPlatformLinkage
import gg.modl.build.forge.ForgeModLayout
import gg.modl.build.forge.WriteForgeMixinConfig
import gg.modl.build.library
import gg.modl.build.modlArtifact
import gg.modl.build.mods.ModAdapterExtension
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModTarget
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.mods.WriteJavaConstants
import gg.modl.build.versionCatalog
import net.ltgt.gradle.errorprone.errorprone
import net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeExtension
import net.neoforged.moddevgradle.legacyforge.dsl.MixinExtension

plugins {
    id("modl.java")
}

group = "gg.modl"

val catalog = versionCatalog
val target = ModTarget.of(project)
val forgeBuild = catalog.findVersion(target.targetCatalogKey).orElseThrow {
    GradleException("Missing version ${target.targetCatalogKey} in gradle/libs.versions.toml")
}.requiredVersion

pluginManager.apply("net.neoforged.moddev.legacyforge")
extensions.getByType<LegacyForgeExtension>().enable {
    forgeVersion = forgeBuild
    setDisableRecompilation(true)
}

val modlAdapter = extensions.create<ModAdapterExtension>(ModAdapterExtension.NAME).apply {
    families.convention(emptyList())
}

the<ModlJavaExtension>().apply {
    host = ModuleHost.FORGE
    toolchain = ModlJavaExtension.serverJava(providers).map { maxOf(target.java, it) }
    release = target.java
    unmarkedPackages.add(ForgeModLayout.MIXIN_PACKAGE)
}

val loaderRoot = layout.projectDirectory.dir("..")

val modIds = tasks.register<WriteJavaConstants>("forgeModIds") {
    group = "build"
    description = "Writes the mod ids the Forge mod names"
    className = ForgeModLayout.MOD_IDS_CLASS
    constants = providers.gradleProperty("plugin.id").map(ForgeModLayout::modIds)
    outputDirectory = layout.buildDirectory.dir("generated/forge-mod-ids")
}

sourceSets.main {
    java.srcDir(loaderRoot.dir("shared/java"))
    java.srcDir(modlAdapter.families.map { names -> names.map { loaderRoot.dir("families/$it/java") } })
    java.srcDir(modIds)
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone.excludedPaths = ".*/build/generated/.*|.*/${ForgeModLayout.MIXIN_PACKAGE.replace('.', '/')}/.*"
}

val modl = ModlClasspath.compile(project, target.java)
sourceSets.main {
    compileClasspath += files(modl.classpath)
}

configurations.compileClasspath {
    ModlClasspath.ANNOTATIONS.forEach(::exclude)
}

dependencies {
    ModlClasspath.DEPENDENCIES(project(":minecraft:core"))
    ModlClasspath.DEPENDENCIES(project(":minecraft:api"))
    ShadedLibrary.entries.forEach { ModlClasspath.DEPENDENCIES(catalog.library(it.catalogAlias)) }
    compileOnly(catalog.library("mixinextras-common"))
    annotationProcessor(catalog.library("mixinextras-common"))
    annotationProcessor(catalog.library("mixin-processor"))
    listOf("asm", "asm-tree", "asm-commons", "asm-util", "asm-analysis", "gson", "guava").forEach { annotationProcessor(catalog.library(it)) }
    "jarJar"(catalog.library("mixinextras-forge"))
}

val mixins = extensions.getByType<MixinExtension>()
mixins.add(sourceSets.main.get(), ForgeModLayout.REFMAP)
mixins.config(ForgeModLayout.MIXIN_CONFIG)

val mixinConfig = tasks.register<WriteForgeMixinConfig>("forgeMixinConfig") {
    group = "build"
    description = "Writes the mixin configuration of the Forge mod"
    java = target.java
    sources.from(loaderRoot.dir("shared/java"))
    sources.from(modlAdapter.families.map { names -> names.map { loaderRoot.dir("families/$it/java") } })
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

val gameLibraries = configurations.compileClasspath.map { classpath -> classpath.filter { it.isFile } }

val verifyModLinkage = tasks.register<VerifyPlatformLinkage>("verifyModLinkage") {
    group = "verification"
    description = "Verifies that every class the Forge mod reaches loads on Java ${target.java} and links against the libraries " +
        "Minecraft ${target.minecraft} and Forge $forgeBuild provide, reading the mod's own classes before reobfuscation"
    pluginJar = tasks.jar.flatMap { it.archiveFile }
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
