plugins {
    base
    id("modl.release")
}

val fabricMods = rootProject.findProject(":minecraft:platforms:fabric")?.subprojects.orEmpty().filter { it.name.startsWith("v") }

dependencies {
    releaseJars(project(":backend"))
    releaseJars(project(":minecraft:distribution"))
    releaseJars(project(":libs:update-protocol"))
    fabricMods.forEach { releaseJars(project(it.path)) }
}

tasks.check {
    dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
