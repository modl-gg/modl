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
    compileOnly(libs.plasmo.voice.server) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.voice.server.proxy.common) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.voice.common) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.voice.protocol) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.slib.api.server) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.slib.api.common) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.kotlin.stdlib) {
        isTransitive = false
    }

    testImplementation(libs.plasmo.voice.server) { isTransitive = false }
    testImplementation(libs.plasmo.voice.server.proxy.common) { isTransitive = false }
    testImplementation(libs.plasmo.voice.common) { isTransitive = false }
    testImplementation(libs.plasmo.voice.protocol) { isTransitive = false }
    testImplementation(libs.plasmo.slib.api.server) { isTransitive = false }
    testImplementation(libs.plasmo.slib.api.common) { isTransitive = false }
    testRuntimeOnly(libs.plasmo.kotlin.stdlib) { isTransitive = false }
    testRuntimeOnly(libs.guava)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "gg.modl.minecraft.platform.voiceplasmo")
    }
}
