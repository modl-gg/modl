import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.minecraft-module")
    id("modl.mockito-agent")
}

modlJava {
    host = ModuleHost.MODDED
    release = 17
}

dependencies {
    compileOnly(project(":minecraft:core"))
    compileOnly(project(":minecraft:server-features"))
    compileOnly(project(":libs:libby:libby-core"))
    compileOnly(libs.slf4j.api)

    testImplementation(project(":minecraft:core"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(platform(libs.mockito.bom))
    testImplementation(libs.mockito.core)
    testRuntimeOnly(libs.junit.platform.launcher)
}
