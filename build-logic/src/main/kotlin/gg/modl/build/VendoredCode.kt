package gg.modl.build

data class VendoredComponent(val license: String, val packageName: String) {
    val packagePath: String
        get() = packageName.replace('.', '/') + "/"
}

object VendoredCode {
    val CIRRUS = VendoredComponent("cirrus-MIT.txt", "dev.simplix.cirrus")
    val LIBBY = VendoredComponent("libby-MIT.txt", "com.alessiodp.libby")
    val SIGNED_VELOCITY = VendoredComponent("signedvelocity-GPL-3.0.txt", "io.github._4drian3d.signedvelocity")
    val PROTOVALIDATE = VendoredComponent("protovalidate-Apache-2.0.txt", "com.buf.validate")

    val ALL = listOf(CIRRUS, LIBBY, SIGNED_VELOCITY, PROTOVALIDATE)

    val LICENSES: List<String> = ALL.map(VendoredComponent::license)

    fun packedIn(classEntries: Collection<String>): List<VendoredComponent> =
        ALL.filter { component -> classEntries.any { it.startsWith(component.packagePath) } }
}
