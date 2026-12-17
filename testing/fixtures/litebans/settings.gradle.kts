pluginManagement {
    includeBuild("../../../build-logic")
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
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../../../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "litebans-fixture"
