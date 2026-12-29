package gg.modl.build.license

import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.attributes.Attribute

class EnumSetAttribute<E : Enum<E>>(name: String, private val valueOf: (String) -> E) {
    val attribute: Attribute<String> = Attribute.of(name, String::class.java)

    fun encode(values: Set<E>): String = values.map { it.name }.sorted().joinToString(SEPARATOR)

    fun decode(value: String?): Set<E> = value.orEmpty().split(SEPARATOR).filter(String::isNotEmpty).map(valueOf).toSortedSet()

    fun declaredBy(artifacts: Collection<ResolvedArtifactResult>): Set<E> =
        artifacts.flatMap { decode(it.variant.attributes.getAttribute(attribute)) }.toSortedSet()

    private companion object {
        const val SEPARATOR = ","
    }
}
