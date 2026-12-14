plugins {
    base
    id("modl.release")
}

val fabricMod = rootProject.findProject(":minecraft:platforms:fabric:distribution")

dependencies {
    releaseJars(project(":backend"))
    releaseJars(project(":minecraft:distribution"))
    releaseJars(project(":libs:update-protocol"))
    if (fabricMod != null) releaseJars(project(fabricMod.path))
}

tasks.check {
    dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
