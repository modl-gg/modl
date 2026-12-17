import gg.modl.build.ModuleHost
import gg.modl.build.fabric.WriteFabricAdapterInterface

plugins {
    id("modl.minecraft-module")
    id("modl.mockito-agent")
}

modlJava {
    host = ModuleHost.FABRIC
    release = 17
}

val adapterInterface = tasks.register<WriteFabricAdapterInterface>("fabricAdapterInterface") {
    group = "build"
    description = "Writes the interface every Minecraft adapter implements, with the entrypoint key the adapters declare"
    outputDirectory = layout.buildDirectory.dir("generated/fabric-adapter-interface")
}

sourceSets.main {
    java.srcDir(adapterInterface)
}

dependencies {
    compileOnly(project(":minecraft:core"))
    compileOnly(project(":minecraft:server-features"))
    compileOnly(project(":libs:libby:libby-core"))
    compileOnly(libs.fabric.loader) { isTransitive = false }

    testImplementation(project(":minecraft:core"))
    testImplementation(libs.fabric.loader) { isTransitive = false }
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(platform(libs.mockito.bom))
    testImplementation(libs.mockito.core)
    testRuntimeOnly(libs.junit.platform.launcher)
}
