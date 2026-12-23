package gg.modl.build

import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.attributes.Attribute

enum class VendoredComponent(val packageName: String, val license: String) {
    CIRRUS("dev.simplix.cirrus", "cirrus-MIT.txt"),
    LIBBY("com.alessiodp.libby", "libby-MIT.txt"),
    SIGNED_VELOCITY("io.github._4drian3d.signedvelocity", "signedvelocity-GPL-3.0.txt"),
    PROTOVALIDATE("com.buf.validate", "protovalidate-Apache-2.0.txt"),
    UNICODE_DATA("gg.modl.chat.text", "unicode-License-v3.txt");

    val packagePath: String
        get() = packageName.replace('.', '/') + "/"

    operator fun contains(entry: String): Boolean = entry.startsWith(packagePath)

    companion object {
        val ATTRIBUTE: Attribute<String> = Attribute.of("gg.modl.module.vendored", String::class.java)

        private const val SEPARATOR = ","

        fun encode(components: Set<VendoredComponent>): String = components.map { it.name }.sorted().joinToString(SEPARATOR)

        fun decode(value: String?): Set<VendoredComponent> =
            value.orEmpty().split(SEPARATOR).filter(String::isNotEmpty).map(::valueOf).toSortedSet()

        fun declaredBy(artifacts: Collection<ResolvedArtifactResult>): Set<VendoredComponent> =
            artifacts.flatMap { decode(it.variant.attributes.getAttribute(ATTRIBUTE)) }.toSortedSet()
    }
}
