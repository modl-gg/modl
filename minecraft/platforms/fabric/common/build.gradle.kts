plugins {
    id("modl.minecraft-module")
    id("modl.mockito-agent")
}

modlJava {
    release = 17
}

dependencies {
    compileOnly(project(":minecraft:core"))

    testImplementation(project(":minecraft:core"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(platform(libs.mockito.bom))
    testImplementation(libs.mockito.core)
    testRuntimeOnly(libs.junit.platform.launcher)
}
