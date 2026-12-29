import gg.modl.build.dependency.GenerateLibraryVersions
import gg.modl.build.dependency.MavenCoordinates
import gg.modl.build.jar.PluginJarContents
import gg.modl.build.jar.PluginRelocations
import gg.modl.build.jar.expandPluginDescriptor
import gg.modl.build.jar.pluginDescriptorProperties
import gg.modl.build.jvm.GenerateJavaConstants
import gg.modl.build.license.VendoredComponent
import gg.modl.build.locale.VerifyLocaleParity
import gg.modl.build.payload.EmbeddedPayloadArchive
import gg.modl.build.requirements.PacketEventsMinimum
import gg.modl.build.testing.TestForks
import org.gradle.api.artifacts.result.ResolvedDependencyResult

plugins {
    id("modl.minecraft-module")
    id("modl.mockito-agent")
}

modlJava {
    vendored.add(VendoredComponent.SIGNED_VELOCITY)
}

val protoLibrary = configurations.dependencyScope("protoLibrary")
val protoLibraryFile = configurations.resolvable("protoLibraryFile") {
    extendsFrom(protoLibrary.get())
    isTransitive = false
    attributes.addAllLater(configurations.runtimeClasspath.get().attributes)
}

dependencies {
    api(project(":minecraft:api"))
    api(project(":libs:update-protocol"))
    implementation(project(":libs:address-scope"))
    implementation(project(":libs:command-redaction"))
    implementation(project(":libs:replay-format"))
    implementation(project(":libs:chat-rules"))
    implementation(project(":libs:voice-format"))
    compileOnly(project(":proto")) { isTransitive = false }
    protoLibrary(project(":proto"))
    implementation(project(":libs:cirrus:cirrus-api"))
    compileOnly(project(":libs:libby:libby-core"))
    compileOnly(libs.protobuf.java)
    compileOnly(libs.lamp.common)
    compileOnly(libs.brigadier)
    compileOnly(libs.snakeyaml)
    compileOnly(libs.java.websocket)

    testImplementation(libs.lamp.common)
    testImplementation(libs.lamp.brigadier)
    testImplementation(libs.brigadier)
    testImplementation(project(":proto"))
    testImplementation(testFixtures(project(":proto")))
    testImplementation(testFixtures(project(":libs:update-protocol")))
    testImplementation(project(":libs:libby:libby-core"))
    testImplementation(libs.guava)
    testImplementation(libs.re2j)
    testImplementation(libs.packetevents.api)
    testImplementation(libs.java.websocket)
    testImplementation(libs.adventure.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(platform(libs.mockito.bom))
    testImplementation(libs.mockito.core)
    testImplementation(libs.gson)
    testImplementation(libs.snakeyaml)
    testImplementation(variantOf(libs.import.hsqldb) { classifier("jdk8") })
    testImplementation(libs.import.h2.legacy)
    testImplementation(libs.sqlite.jdbc)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val generateTemplates = tasks.register<Copy>("generateTemplates") {
    from("src/main/java-templates")
    into(layout.buildDirectory.dir("generated/sources/templates/java/main"))
    expandPluginDescriptor(pluginDescriptorProperties(), "**/*")
    filteringCharset = "UTF-8"
}

val runtimeLibraries = mapOf<String, Pair<Provider<MinimalExternalModuleDependency>, String?>>(
    "SNAKEYAML" to (libs.snakeyaml to null),
    "GSON" to (libs.gson to null),
    "JAVA_WEBSOCKET" to (libs.java.websocket to null),
    "LAMP_COMMON" to (libs.lamp.common to null),
    "LAMP_BRIGADIER" to (libs.lamp.brigadier to null),
    "LAMP_BUKKIT" to (libs.lamp.bukkit to null),
    "LAMP_VELOCITY" to (libs.lamp.velocity to null),
    "LAMP_BUNGEE" to (libs.lamp.bungee to null),
    "SLF4J_API" to (libs.slf4j.api to null),
    "SLF4J_SIMPLE" to (libs.slf4j.simple to null),
    "PROTOBUF_JAVA" to (libs.protobuf.java.asProvider() to null),
    "RE2J" to (libs.re2j to null),
    "IMPORT_HSQLDB" to (libs.import.hsqldb to "jdk8"),
    "IMPORT_H2_LEGACY" to (libs.import.h2.legacy to null),
    "IMPORT_SQLITE" to (libs.sqlite.jdbc to null),
    "IMPORT_MARIADB" to (libs.import.mariadb to null),
    "IMPORT_POSTGRESQL" to (libs.import.postgresql to null),
)
val bundledProtoLibrary = "PROTO"

val unpinnedRelocationProviders = PluginRelocations.SHARED_CLASS_LOADER.map { it.providedBy }.toSet() - runtimeLibraries.keys -
    bundledProtoLibrary
check(unpinnedRelocationProviders.isEmpty()) {
    "PluginRelocations relocates packages provided by runtime libraries that core does not pin: $unpinnedRelocationProviders"
}

val generateLibraryVersions = tasks.register<GenerateLibraryVersions>("generateLibraryVersions") {
    className = "gg.modl.minecraft.core.LibraryVersions"
    outputDirectory = layout.buildDirectory.dir("generated/sources/libraryVersions/java/main")
    relocations = PluginRelocations.ALL
    sharedClassLoaderRelocations = PluginRelocations.SHARED_CLASS_LOADER
    runtimeLibraries.forEach { (constantName, pinned) ->
        val (library, classifier) = pinned
        val dependency = library.get()
        val coordinates = MavenCoordinates(
            dependency.module.group, dependency.module.name, dependency.versionConstraint.requiredVersion, classifier,
        )
        val artifact = configurations.detachedConfiguration(project.dependencies.create(coordinates.toString())).apply {
            isTransitive = false
        }
        pin(constantName, provider { coordinates }, artifact, PluginRelocations.relocates(constantName))
    }
    val protoCoordinates = protoLibraryFile.flatMap { it.incoming.resolutionResult.rootComponent }.map { root ->
        val proto = root.dependencies.filterIsInstance<ResolvedDependencyResult>().single().selected.moduleVersion
            ?: throw GradleException("The proto library has no module version")
        MavenCoordinates(proto.group, proto.name, proto.version)
    }
    pin(bundledProtoLibrary, protoCoordinates, protoLibraryFile.get(), PluginRelocations.relocates(bundledProtoLibrary))
}

val generatePluginJarLayout = tasks.register<GenerateJavaConstants>("generatePluginJarLayout") {
    className = PluginJarContents.RUNTIME_LAYOUT_CLASS
    constants = PluginJarContents.RUNTIME_LAYOUT_CONSTANTS
    outputDirectory = layout.buildDirectory.dir("generated/sources/pluginJarLayout/java/main")
}

val generateEmbeddedPayloadLayout = tasks.register<GenerateJavaConstants>("generateEmbeddedPayloadLayout") {
    className = EmbeddedPayloadArchive.RUNTIME_LAYOUT_CLASS
    constants = EmbeddedPayloadArchive.RUNTIME_LAYOUT_CONSTANTS
    outputDirectory = layout.buildDirectory.dir("generated/sources/embeddedPayloadLayout/java/main")
}

val generatePacketEventsMinimum = tasks.register<GenerateJavaConstants>("generatePacketEventsMinimum") {
    className = PacketEventsMinimum.RUNTIME_CLASS
    constants = libs.versions.packetevents.minimum.map(PacketEventsMinimum::runtimeConstants)
    outputDirectory = layout.buildDirectory.dir("generated/sources/packetEventsMinimum/java/main")
}

sourceSets.main {
    java.srcDir(generateTemplates)
    java.srcDir(generateLibraryVersions)
    java.srcDir(generatePluginJarLayout)
    java.srcDir(generateEmbeddedPayloadLayout)
    java.srcDir(generatePacketEventsMinimum)
}

val verifyLocaleParity = tasks.register<VerifyLocaleParity>("verifyLocaleParity") {
    group = "verification"
    description = "Fails when a locale file has other keys or placeholders than en_US.yml."
    localeDirectory = layout.projectDirectory.dir("src/main/resources/gg/modl/minecraft/core/locale")
    referenceLocale = "en_US.yml"
    report = layout.buildDirectory.file("locale-parity/report.txt")
}

tasks.processResources {
    dependsOn(verifyLocaleParity)
}

tasks.check {
    dependsOn(verifyLocaleParity)
}

tasks.test {
    maxParallelForks = TestForks.of(providers).get()
}
