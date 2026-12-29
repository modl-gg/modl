import gg.modl.build.license.VendoredComponent
import gg.modl.build.proto.ProtoAudience
import gg.modl.build.proto.ProtoAudiences
import gg.modl.build.proto.VerifyProtoAudiences

plugins {
    id("modl.proto-module")
    `java-test-fixtures`
}

modlJava {
    vendored.add(VendoredComponent.PROTOVALIDATE)
}

modlProto {
    audience = ProtoAudience.WIRE
}

dependencies {
    testFixturesApi(libs.protobuf.java)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val verifyProtoAudiences = tasks.register<VerifyProtoAudiences>("verifyProtoAudiences") {
    group = "verification"
    description = "Fails when ${ProtoAudiences.WIRE_FILES} names a missing file or a wire proto file imports a panel proto file"
    protoSources = layout.settingsDirectory.dir(ProtoAudiences.PROTO_SOURCES)
    wireFiles = layout.settingsDirectory.file(ProtoAudiences.WIRE_FILES)
    report = layout.buildDirectory.file("proto-audiences/report.txt")
}

tasks.check {
    dependsOn(verifyProtoAudiences)
}

tasks.register<JavaExec>("regenerateNetworkFixtures") {
    group = "verification"
    description = "Rewrites the shared network envelope fixtures from NetworkEnvelopeFixtureMessages after a deliberate contract change"
    classpath = sourceSets["testFixtures"].runtimeClasspath
    mainClass = "gg.modl.proto.fixtures.NetworkEnvelopeFixtureGenerator"
    args(layout.projectDirectory.dir("src/testFixtures/resources/network").asFile.absolutePath)
}

tasks.jar {
    from(layout.settingsDirectory.file("licenses/protovalidate-Apache-2.0.txt")) {
        into("META-INF/licenses")
    }
}
