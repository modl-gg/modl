import gg.modl.build.ModuleHost

plugins {
    id("modl.libby-module")
}

modlJava {
    host = ModuleHost.BUNGEECORD
}

dependencies {
    api(project(":libs:libby:libby-core"))
    compileOnly(libs.bungeecord.api)
}
