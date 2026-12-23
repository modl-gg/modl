plugins {
    id("modl.java")
}

group = "gg.modl.voice"
description = "Per-speaker voice buffers and clip capture"

dependencies {
    api(project(":libs:voice-format"))
    api(project(":libs:evidence-budget"))
    compileOnly(project(":proto")) { isTransitive = false }
    compileOnly(libs.protobuf.java)

    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)

    testImplementation(project(":proto"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
