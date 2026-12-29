import gg.modl.build.jar.ModuleHost

plugins {
    id("modl.minecraft-module")
}

modlJava {
    host = ModuleHost.COMPILE_ONLY
}

dependencies {
    compileOnly(libs.spigot.api)
}
