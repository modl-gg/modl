plugins {
    id("modl.java")
}

group = "gg.modl.evidence"
description = "One evidence memory budget shared by replay and voice recording"

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
