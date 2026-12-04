plugins {
    id("modl.minecraft-module")
}

dependencies {
    compileOnly(libs.spigot.api)
}

tasks.processResources {
    from(file("../../../minecraft/core/src/test/resources/gg/modl/minecraft/core/imports/litebans/schema.sql"))
}

tasks.jar {
    archiveFileName = "litebans-fixture.jar"
}
