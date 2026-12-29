import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.minecraft-module")
}

modlJava {
    host = ModuleHost.ADVENTURE_CHAT
}

dependencies {
    implementation(project(":minecraft:core"))
    compileOnly(libs.adventure.api)

    testImplementation(libs.adventure.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "gg.modl.minecraft.platform.adventurechat")
    }
}
