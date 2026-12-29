import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.libby-module")
}

modlJava {
    host = ModuleHost.SPIGOT
}

dependencies {
    api(project(":libs:libby:libby-core"))
    compileOnly(libs.spigot.api)
}
