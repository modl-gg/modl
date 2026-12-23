plugins {
    id("modl.java")
}

group = "gg.modl.voice"
description = "Voice clip container format: reader, writer, and upload scan"

dependencies {
    compileOnly(project(":proto")) { isTransitive = false }
    compileOnly(libs.protobuf.java)

    testImplementation(project(":proto"))
    testImplementation(libs.concentus)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val goldenSources = layout.projectDirectory.dir("src/test/resources/gg/modl/voice/format")
val regenerateGolden = providers.gradleProperty("modl.regenerateVoiceGolden").map(String::toBoolean).orElse(false)

tasks.test {
    inputs.property("regenerateVoiceGolden", regenerateGolden)
    systemProperty("modl.voiceGoldenSources", goldenSources.asFile.absolutePath)
    systemProperty("modl.regenerateVoiceGolden", regenerateGolden.get())
}
