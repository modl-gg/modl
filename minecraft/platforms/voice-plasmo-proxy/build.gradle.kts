import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.minecraft-module")
}

modlJava {
    host = ModuleHost.PROXY
}

dependencies {
    implementation(project(":minecraft:core"))
    implementation(project(":minecraft:platforms:voice-plasmo"))
    compileOnly(libs.plasmo.voice.proxy) {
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
    compileOnly(libs.plasmo.slib.api.proxy) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.slib.api.common) {
        isTransitive = false
    }
    compileOnly(libs.plasmo.kotlin.stdlib) {
        isTransitive = false
    }
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "gg.modl.minecraft.platform.voiceplasmoproxy")
    }
}
