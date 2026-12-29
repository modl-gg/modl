package gg.modl.build.license

import gg.modl.build.jar.ClassPaths

enum class VendoredComponent(val packageName: String, val license: String) {
    CIRRUS("dev.simplix.cirrus", "cirrus-MIT.txt"),
    LIBBY("com.alessiodp.libby", "libby-MIT.txt"),
    SIGNED_VELOCITY("io.github._4drian3d.signedvelocity", "signedvelocity-GPL-3.0.txt"),
    PROTOVALIDATE("com.buf.validate", "protovalidate-Apache-2.0.txt");

    val packagePath: String
        get() = ClassPaths.packagePath(packageName)

    operator fun contains(entry: String): Boolean = entry.startsWith(packagePath)

    companion object {
        val ATTRIBUTE = EnumSetAttribute("gg.modl.module.vendored", ::valueOf)
    }
}
