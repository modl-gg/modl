import gg.modl.build.jar.ModuleHost
import gg.modl.build.jvm.JavaStrictness
import gg.modl.build.jvm.LintArguments
import gg.modl.build.jvm.ModlJavaExtension
import gg.modl.build.license.ThirdPartyData
import gg.modl.build.license.VendoredComponent
import gg.modl.build.version.library
import gg.modl.build.version.versionCatalog
import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    `java-library`
    id("net.ltgt.errorprone")
}

val modlJava = extensions.create<ModlJavaExtension>("modlJava").apply {
    toolchain.convention(ModlJavaExtension.serverJava(providers))
    release.convention(ModlJavaExtension.minecraftJava(providers))
    strictness.convention(JavaStrictness.NULL_CHECKED)
    unmarkedPackages.convention(emptySet())
    host.convention(ModuleHost.ANY)
    vendored.convention(emptySet())
    thirdPartyData.convention(emptySet())
}

listOf(JavaPlugin.API_ELEMENTS_CONFIGURATION_NAME, JavaPlugin.RUNTIME_ELEMENTS_CONFIGURATION_NAME).forEach { name ->
    configurations.named(name) {
        attributes.attributeProvider(ModuleHost.ATTRIBUTE, modlJava.host.map { it.name })
        attributes.attributeProvider(VendoredComponent.ATTRIBUTE.attribute, modlJava.vendored.map(VendoredComponent.ATTRIBUTE::encode))
        attributes.attributeProvider(ThirdPartyData.ATTRIBUTE.attribute, modlJava.thirdPartyData.map(ThirdPartyData.ATTRIBUTE::encode))
    }
}

version = providers.gradleProperty("modl.version").get()

java {
    toolchain {
        languageVersion = modlJava.toolchain.map(JavaLanguageVersion::of)
    }
}

val catalog = versionCatalog

dependencies {
    errorprone(catalog.library("errorprone-core"))
    errorprone(catalog.library("nullaway"))
    compileOnlyApi(catalog.library("jspecify"))
    testCompileOnly(catalog.library("jspecify"))
}

val nullChecked = modlJava.strictness.map { it.nullChecked }

sourceSets.configureEach {
    val nullCheckedSourceSet = name != SourceSet.TEST_SOURCE_SET_NAME
    tasks.named<JavaCompile>(compileJavaTaskName) {
        options.errorprone {
            compilingTestOnlyCode = !nullCheckedSourceSet
            checks.put("NullAway", nullChecked.map { if (it && nullCheckedSourceSet) CheckSeverity.ERROR else CheckSeverity.OFF })
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
    options.compilerArgumentProviders.add(LintArguments(modlJava.strictness))
    options.errorprone {
        enabled = modlJava.strictness.map { it.bugChecked }
        disableWarningsInGeneratedCode = true
        excludedPaths = ".*/build/generated/.*"
        checkOptions.put("NullAway:AnnotatedPackages", ModlJavaExtension.NULL_MARKED_PACKAGES)
        checkOptions.putAll(modlJava.unmarkedPackages.map { packages ->
            if (packages.isEmpty()) emptyMap() else mapOf("NullAway:UnannotatedSubPackages" to packages.sorted().joinToString(","))
        })
        checkOptions.put("NullAway:JSpecifyMode", "true")
        checkOptions.put("NullAway:ExternalInitAnnotations", "lombok.NoArgsConstructor")
        disable(*ModlJavaExtension.DISABLED_BUG_CHECKS.toTypedArray())
    }
}

tasks.named<JavaCompile>("compileJava") {
    options.release = modlJava.release
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
