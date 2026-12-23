plugins {
    id("modl.java")
}

group = "gg.modl.voice"
description = "Voice clip container format: reader, writer, and upload scan"

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
