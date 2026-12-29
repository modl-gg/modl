import gg.modl.build.jvm.JavaStrictness
import gg.modl.build.jvm.ModlJavaExtension
import gg.modl.build.proto.ModlProtoExtension
import gg.modl.build.proto.ProtoAudiences
import gg.modl.build.proto.SelectGeneratedProtoSources
import gg.modl.build.version.library
import gg.modl.build.version.versionCatalog

plugins {
    id("modl.java")
}

group = "gg.modl"

the<ModlJavaExtension>().apply {
    strictness = JavaStrictness.EXEMPT
}

val modlProto = extensions.create<ModlProtoExtension>("modlProto")

val selectGeneratedProtoSources = tasks.register<SelectGeneratedProtoSources>("selectGeneratedProtoSources") {
    description = "Copies the generated Java of this module's proto audience, as ${ProtoAudiences.WIRE_FILES} assigns it"
    generatedSources = layout.settingsDirectory.dir(ProtoAudiences.GENERATED_JAVA)
    wireFiles = layout.settingsDirectory.file(ProtoAudiences.WIRE_FILES)
    audience = modlProto.audience
    outputDirectory = layout.buildDirectory.dir("generated/sources/proto/java/main")
}

sourceSets.main {
    java.srcDir(selectGeneratedProtoSources)
}

dependencies {
    api(versionCatalog.library("protobuf-java"))
}

tasks.jar {
    entryCompression = ZipEntryCompression.STORED
}
