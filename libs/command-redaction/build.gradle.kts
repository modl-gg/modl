plugins {
    id("modl.java")
}

group = "gg.modl"
description = "modl command redaction: the one list of credential commands and the redactor shared by the server and the plugin"

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
