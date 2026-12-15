package gg.modl.build

object PluginJarContents {
    const val UPLOAD_BUDGET_BYTES = 15_300_000L
    const val LICENSES_DIRECTORY = "META-INF/licenses"

    val BUNDLED_LICENSES = listOf(
        "cirrus-MIT.txt",
        "libby-MIT.txt",
        "signedvelocity-GPL-3.0.txt",
        "protovalidate-Apache-2.0.txt",
    )
}
