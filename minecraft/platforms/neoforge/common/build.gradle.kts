import gg.modl.build.ModuleHost
import gg.modl.build.mods.ModLoader
import gg.modl.build.mods.ModTargets
import gg.modl.build.neoforge.WriteNeoForgeContractSources

plugins {
    id("modl.minecraft-module")
}

val neoForgeTargets = ModTargets.read(providers, layout.settingsDirectory, ModLoader.NEOFORGE)

modlJava {
    host = ModuleHost.NEOFORGE
    release = neoForgeTargets.minOf { it.java }
}

val contractSources = tasks.register<WriteNeoForgeContractSources>("neoforgeContractSources") {
    group = "build"
    description = "Writes the interface every Minecraft adapter implements, the adapter of each supported Minecraft release, and the mod ids the mod names"
    modId = providers.gradleProperty("plugin.id")
    adapters = neoForgeTargets.associate { it.minecraft to it.projectName }
    outputDirectory = layout.buildDirectory.dir("generated/neoforge-contract-sources")
}

sourceSets.main {
    java.srcDir(contractSources)
}

dependencies {
    compileOnly(project(":minecraft:platforms:modded:outer"))
    compileOnly(libs.neoforge.fml.loader) { isTransitive = false }
    compileOnly(libs.neoforge.bus) { isTransitive = false }
    compileOnly(variantOf(libs.neoforge.mergetool) { classifier("api") }) { isTransitive = false }
    compileOnly(libs.maven.artifact)
    compileOnly(libs.sponge.mixin) { isTransitive = false }
    compileOnly(libs.asm.tree)

    testImplementation(libs.sponge.mixin) { isTransitive = false }
    testImplementation(libs.asm.tree)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
