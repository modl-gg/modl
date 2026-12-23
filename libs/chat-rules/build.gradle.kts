plugins {
    id("modl.java")
}

group = "gg.modl.chat"
description = "Chat rule engine: normalization, term lists, regex, and heuristics"

dependencies {
    compileOnly(libs.re2j)

    testImplementation(libs.re2j)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
