plugins {
    id("modl.minecraft-module")
    id("modl.mockito-agent")
}

modlJava {
    release = 17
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
