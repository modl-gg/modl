import gg.modl.build.dependency.ModlArtifacts
import gg.modl.build.dependency.modlArtifact
import gg.modl.build.forge.ForgeModLayout
import gg.modl.build.forge.WriteForgeMixinConfig
import gg.modl.build.jar.ClassPaths
import gg.modl.build.jar.ModuleHost
import gg.modl.build.jvm.FileSystemProperty
import gg.modl.build.jvm.GenerateJavaConstants
import gg.modl.build.jvm.ModlJavaExtension
import gg.modl.build.mods.AdapterLinkage
import gg.modl.build.mods.ModAdapterSources
import gg.modl.build.mods.ModRelocations
import gg.modl.build.mods.ModTarget
import gg.modl.build.mods.ModlClasspath
import gg.modl.build.version.library
import gg.modl.build.version.version
import gg.modl.build.version.versionCatalog
import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import net.ltgt.gradle.errorprone.errorprone
import net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeExtension
import net.neoforged.moddevgradle.legacyforge.dsl.MixinExtension
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts

plugins {
    id("modl.java")
    id("modl.mockito-agent")
    id("modl.quick-tests")
}

group = "gg.modl"

val catalog = versionCatalog
val target = ModTarget.of(project)
val forgeBuild = catalog.version(target.targetCatalogKey)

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

val modIds = tasks.register<GenerateJavaConstants>("forgeModIds") {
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
    options.errorprone.excludedPaths = ".*/build/generated/.*|.*/${ClassPaths.packagePath(ForgeModLayout.MIXIN_PACKAGE)}.*"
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

val linkage = AdapterLinkage.of(project, target)

val linkageJar = tasks.register<ShadowJar>("linkageJar") {
    group = "build"
    description = "Relocates the Forge mod's own classes like the shipped jar, before reobfuscation, for the linkage check"
    from(sourceSets.main.map { it.output })
    archiveClassifier = "linkage"
    configurations = emptyList()
    ModRelocations.ALL.forEach { relocation -> relocate(relocation.pattern, relocation.destination) }
}

linkage.verify("verifyModLinkage", "the Forge mod, read as its relocated classes before reobfuscation,",
    linkageJar.flatMap { it.archiveFile }, ForgeModLayout.MOD_METADATA, ForgeModLayout.SERVER_PROVIDED_PACKAGES,
    configure = { runtimeLoadedLibraries.from(linkage.shippedModJar) }, platform = { entryPoint = ForgeModLayout.MOD_CLASS })

val namedToRuntimeMappings = layout.file(tasks.named<CreateMinecraftArtifacts>("createMinecraftArtifacts")
    .flatMap { it.additionalResults.getting(ForgeModLayout.NAMED_TO_RUNTIME_RESULT) })

tasks.test {
    jvmArgumentProviders.add(FileSystemProperty(ForgeModLayout.NAMED_TO_RUNTIME_PROPERTY, namedToRuntimeMappings))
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
