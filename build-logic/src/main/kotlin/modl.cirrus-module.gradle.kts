import gg.modl.build.jvm.JavaStrictness
import gg.modl.build.jvm.ModlJavaExtension
import gg.modl.build.license.VendoredComponent
import gg.modl.build.version.library
import gg.modl.build.version.versionCatalog

plugins {
    id("modl.java")
}

group = "gg.modl.minecraft.cirrus"
version = "4.2.4"

the<ModlJavaExtension>().apply {
    strictness = JavaStrictness.BUG_CHECKED
    vendored.add(VendoredComponent.CIRRUS)
}

val catalog = versionCatalog

dependencies {
    listOf("guava", "slf4j-api").map(catalog::library).forEach { library ->
        compileOnly(library)
        testImplementation(library)
    }
    val lombok = catalog.library("lombok")
    compileOnly(lombok)
    annotationProcessor(lombok)
    testCompileOnly(lombok)
    testAnnotationProcessor(lombok)

    testImplementation(platform(catalog.library("junit-bom")))
    testImplementation(catalog.library("junit-jupiter"))
    testRuntimeOnly(catalog.library("junit-platform-launcher"))
}
