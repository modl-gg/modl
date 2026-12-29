import gg.modl.build.jar.ModuleHost
import gg.modl.build.jvm.ModlJavaExtension

plugins {
    id("modl.cirrus-module")
}

modlJava {
    host = ModuleHost.VELOCITY
    release = ModlJavaExtension.velocityJava(providers)
}

dependencies {
    api(project(":libs:cirrus:cirrus-common"))
    compileOnly(libs.velocity.api)
    compileOnly(libs.packetevents.velocity)
}
