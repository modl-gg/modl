import gg.modl.build.mods.ModLoader

plugins {
    id("modl.release")
}

val shippedMods = ModLoader.entries.mapNotNull { rootProject.findProject(it.distributionPath) }

dependencies {
    releaseJars(project(":backend"))
    releaseJars(project(":minecraft:distribution"))
    releaseTool(project(":libs:update-protocol"))
    shippedMods.forEach { releaseJars(project(it.path)) }
}

tasks.check {
    dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
