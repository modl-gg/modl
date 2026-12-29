import gg.modl.build.jar.ModuleHost
import gg.modl.build.jar.expandPluginDescriptor
import gg.modl.build.jar.pluginDescriptorProperties

plugins {
    id("modl.minecraft-module")
    id("modl.mockito-agent")
}

modlJava {
    host = ModuleHost.BUNGEECORD
}

dependencies {
    compileOnly(libs.bungeecord.api)

    implementation(project(":minecraft:core"))
    implementation(project(":minecraft:platforms:bungee-chat"))
    implementation(project(":minecraft:platforms:voice-plasmo-proxy"))
    implementation(project(":minecraft:api"))

    compileOnly(libs.lamp.common)
    compileOnly(libs.lamp.bungee)
    implementation(project(":libs:cirrus:cirrus-bungeecord"))

    implementation(project(":libs:libby:libby-core"))
    implementation(project(":libs:libby:libby-bungee"))

    compileOnly(libs.packetevents.bungeecord)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(platform(libs.mockito.bom))
    testImplementation(libs.mockito.core)
    testImplementation(libs.bungeecord.api)
    testImplementation(libs.lamp.common)
    testImplementation(libs.lamp.bungee)
}

tasks.processResources {
    expandPluginDescriptor(pluginDescriptorProperties(), "bungee.yml")
}

tasks.jar {
    manifest {
        attributes("Automatic-Module-Name" to "gg.modl.minecraft.platform.bungee.plugin")
    }
}
