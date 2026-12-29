import gg.modl.build.jvm.JavaStrictness
import gg.modl.build.jvm.ModlJavaExtension
import gg.modl.build.license.VendoredComponent
import gg.modl.build.version.library
import gg.modl.build.version.versionCatalog

plugins {
    id("modl.java")
}

group = "com.alessiodp.libby"
version = "2.0.0-SNAPSHOT"

the<ModlJavaExtension>().apply {
    strictness = JavaStrictness.EXEMPT
    vendored.add(VendoredComponent.LIBBY)
}

dependencies {
    compileOnly(versionCatalog.library("jetbrains-annotations"))
}
