plugins {
    id("modl.minecraft-module")
}

modlJava {
    release = 25
}

dependencies {
    compileOnly(libs.paper.modern.api)
    compileOnly(project(":minecraft:platforms:spigot"))

    compileOnly(project(":minecraft:core"))
    compileOnly(project(":minecraft:server-features"))

    compileOnly(libs.lamp.common)
    compileOnly(libs.lamp.bukkit)
    compileOnly(libs.lamp.brigadier)
    compileOnly(libs.brigadier)
}