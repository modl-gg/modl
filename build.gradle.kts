plugins {
    id("modl.release")
}

dependencies {
    releaseJars(project(":backend"))
    releaseJars(project(":minecraft:distribution"))
    releaseTool(project(":libs:update-protocol"))
}

tasks.check {
    dependsOn(gradle.includedBuild("build-logic").task(":check"))
}
