import gg.modl.build.ModuleHost

plugins {
    id("modl.cirrus-module")
}

modlJava {
    host = ModuleHost.VELOCITY
    release = 17
}

dependencies {
    api(project(":libs:cirrus:cirrus-common"))
    compileOnly(libs.velocity.api)
    compileOnly(libs.packetevents.velocity)
}
