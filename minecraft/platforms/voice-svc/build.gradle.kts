import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.minecraft-module")
}

modlJava {
    host = ModuleHost.GAME_SERVER
}

dependencies {
    implementation(project(":minecraft:core"))
    implementation(project(":libs:voice-format"))
    compileOnly(libs.svc.api) {
        isTransitive = false
    }

    testImplementation(libs.svc.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "gg.modl.minecraft.platform.voicesvc")
    }
}
