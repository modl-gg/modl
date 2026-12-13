dependencyResolutionManagement {
    repositories {
        mavenCentral()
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
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
