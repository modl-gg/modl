import gg.modl.build.ModuleHost

plugins {
    id("modl.minecraft-module")
}

modlJava {
    host = ModuleHost.COMPILE_ONLY
}

dependencies {
    compileOnly(libs.spigot.api)
}
