plugins {
    id("modl.cirrus-module")
}

dependencies {
    compileOnly(libs.packetevents.api)
    compileOnly(libs.adventure.api)
    compileOnly(libs.adventure.minimessage)

    testImplementation(libs.packetevents.api)
    testImplementation(libs.adventure.api)
    testImplementation(libs.adventure.minimessage)
}
