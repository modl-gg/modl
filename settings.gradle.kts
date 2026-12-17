pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        exclusiveContent {
            forRepository {
                maven("https://maven.fabricmc.net/") {
                    name = "fabric"
                }
            }
            filter {
                includeGroupAndSubgroups("net.fabricmc")
            }
        }
    }
}

plugins {
    id("modl.fabric-repositories")
    id("modl.repositories")
    id("modl.fabric-projects")
}

rootProject.name = "modl"

include(":proto")

include(":backend")

include(":minecraft:api")
include(":minecraft:core")
include(":minecraft:server-features")
include(":minecraft:platforms:spigot")
include(":minecraft:platforms:spigot-sv")
include(":minecraft:platforms:vulcan-api-stub")
include(":minecraft:platforms:intave-api-stub")
include(":minecraft:platforms:velocity")
include(":minecraft:platforms:bungee")
include(":minecraft:platforms:bungee-chat")
include(":minecraft:platforms:adventure-chat")
include(":minecraft:distribution")

include(":libs:address-scope")
include(":libs:command-redaction")
include(":libs:update-protocol")
include(":libs:replay-format")
include(":libs:replay-recording")
listOf("api", "common", "spigot", "bungeecord", "velocity").forEach { module ->
    include(":libs:cirrus:cirrus-$module")
}
listOf("core", "bukkit", "bungee", "velocity").forEach { module ->
    include(":libs:libby:libby-$module")
    project(":libs:libby:libby-$module").projectDir = file("libs/libby/$module")
}
