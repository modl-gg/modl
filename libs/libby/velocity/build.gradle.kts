import gg.modl.build.ModlJavaExtension
import gg.modl.build.ModuleHost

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
