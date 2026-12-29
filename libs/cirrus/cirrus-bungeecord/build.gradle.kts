import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.cirrus-module")
}

modlJava {
    host = ModuleHost.BUNGEECORD
}

dependencies {
    api(project(":libs:cirrus:cirrus-common"))
    compileOnly(libs.bungeecord.api)
    compileOnly(libs.packetevents.bungeecord)
}
