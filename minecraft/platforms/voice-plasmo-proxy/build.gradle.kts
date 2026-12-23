import gg.modl.build.ModuleHost

plugins {
    id("modl.minecraft-module")
}

modlJava {
    host = ModuleHost.PROXY
}

dependencies {
    implementation(project(":minecraft:core"))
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

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "gg.modl.minecraft.platform.voiceplasmoproxy")
    }
}
