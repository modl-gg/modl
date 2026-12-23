import gg.modl.build.VendoredComponent
import gg.modl.build.unicode.GenerateUnicodeTables
import gg.modl.build.unicode.UnicodeSource

plugins {
    id("modl.java")
}

modlJava {
    vendored.add(VendoredComponent.UNICODE_DATA)
}

group = "gg.modl.chat"
description = "Chat rule engine: normalization, term lists, regex, and heuristics"

val pinnedUnicodeVersion = "18.0.0"

val vectors = sourceSets.create("vectors") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

val benchmark = sourceSets.create("benchmark") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

dependencies {
    implementation(project(":libs:address-scope"))
    compileOnly(project(":proto")) { isTransitive = false }
    compileOnly(libs.protobuf.java)
    compileOnly(libs.re2j)

    "benchmarkImplementation"(project(":proto"))
    "benchmarkImplementation"(project(":libs:address-scope"))
    "benchmarkImplementation"(libs.re2j)

    testImplementation(vectors.output)
    testImplementation(project(":proto"))
    testImplementation(libs.re2j)
    testImplementation(libs.asm)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val generateUnicodeTables = tasks.register<GenerateUnicodeTables>("generateUnicodeTables") {
    group = "build"
    description = "Generates the Unicode $pinnedUnicodeVersion folding, skeleton, and script tables from the pinned Unicode data files"
    unicodeVersion = pinnedUnicodeVersion
    sources = layout.projectDirectory.dir("src/unicode/$pinnedUnicodeVersion")
    checksums = mapOf(
        UnicodeSource.UNICODE_DATA to "0736451de439ae7baf1425136617da495e09ee5afbe6e394374db7009ea08950",
        UnicodeSource.CASE_FOLDING to "a004797658a457bec4dc11683e39f69249ea3b595b752dbea6721c4c9f587b0d",
        UnicodeSource.PROP_LIST to "f438f532e8737bb8a2702126cdf9c4af5e357c58c7acf9d9eb2fc7c1a1d955d6",
        UnicodeSource.DERIVED_CORE_PROPERTIES to "09c928886a178fcafd93c29e4bd59073a058e5a100b716d425cb563ab50f68c9",
        UnicodeSource.SCRIPTS to "0071fd81b6aeae25f6e8bce8efec3066a6476a91b49bdb2f52dc76e817862a6a",
        UnicodeSource.CONFUSABLES to "6ed3ee967c9dfdf6677d563c9985182fbc50a2efb7d6059cd57b2e2ce18f5b92",
    )
    resourcePath = "gg/modl/chat/text/unicode-tables.bin"
    outputDirectory = layout.buildDirectory.dir("generated/unicode-tables")
}

sourceSets.main {
    resources.srcDir(generateUnicodeTables)
}

tasks.named<JavaCompile>(vectors.compileJavaTaskName) {
    options.release = modlJava.release
}

fun vectorCheck(release: Int) = tasks.register<JavaExec>("verifyNormalizationOnJava$release") {
    group = "verification"
    description = "Checks the normalization vectors on a Java $release runtime"
    classpath = vectors.runtimeClasspath
    mainClass = "gg.modl.chat.vectors.NormalizationVectors"
    javaLauncher = javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(release)
    }
}

vectorCheck(8)
val vectorsOnNewestJava = vectorCheck(25)

tasks.check {
    dependsOn(vectorsOnNewestJava)
}

tasks.register<JavaExec>("benchmark") {
    group = "verification"
    description = "Measures the chat rule engine on 256-character messages and writes a report; it never fails the build"
    classpath = benchmark.runtimeClasspath
    mainClass = "gg.modl.chat.benchmark.ChatRulesBenchmark"
    args(layout.buildDirectory.file("reports/chat-rules-benchmark.txt").get().asFile.absolutePath)
}
