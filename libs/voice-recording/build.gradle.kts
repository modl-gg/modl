plugins {
    id("modl.java")
}

group = "gg.modl.voice"
description = "Per-speaker voice buffers and clip capture"

dependencies {
    api(project(":libs:voice-format"))
    api(project(":libs:evidence-budget"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
