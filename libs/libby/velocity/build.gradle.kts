import gg.modl.build.ModuleHost

plugins {
    id("modl.libby-module")
}

modlJava {
    host = ModuleHost.VELOCITY
    release = 17
}

dependencies {
    api(project(":libs:libby:libby-core"))
    compileOnly(libs.velocity.api)
}
