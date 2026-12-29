import gg.modl.build.jar.ModuleHost
import gg.modl.build.jvm.ModlJavaExtension

plugins {
    id("modl.libby-module")
}

modlJava {
    host = ModuleHost.VELOCITY
    release = ModlJavaExtension.velocityJava(providers)
}

dependencies {
    api(project(":libs:libby:libby-core"))
    compileOnly(libs.velocity.api)
}
