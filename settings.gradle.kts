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
    id("modl.repositories")
    id("modl.mod-projects")
}

rootProject.name = "modl"

include(":proto")
include(":proto:proto-panel")
project(":proto:proto-panel").projectDir = file("proto/panel")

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
include(":minecraft:platforms:voice-svc")
include(":minecraft:platforms:voice-plasmo")
include(":minecraft:platforms:voice-plasmo-proxy")
include(":minecraft:distribution")

include(":libs:address-scope")
include(":libs:command-redaction")
include(":libs:update-protocol")
include(":libs:replay-format")
include(":libs:replay-recording")
include(":libs:evidence-budget")
include(":libs:voice-format")
include(":libs:voice-recording")
include(":libs:chat-rules")
listOf("api", "common", "spigot", "bungeecord", "velocity").forEach { module ->
    include(":libs:cirrus:cirrus-$module")
}
listOf("core", "bukkit", "bungee", "velocity").forEach { module ->
    include(":libs:libby:libby-$module")
    project(":libs:libby:libby-$module").projectDir = file("libs/libby/$module")
}
