import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.minecraft-module")
}

modlJava {
    host = ModuleHost.BUNGEE_CHAT
}

dependencies {
    implementation(project(":minecraft:core"))
    compileOnly(libs.bungeecord.chat.legacy)

    testImplementation(libs.bungeecord.chat.legacy)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "gg.modl.minecraft.platform.bungeechat")
    }
}
