package gg.modl.build.domains

import org.gradle.api.GradleException

class TopLevelDomainList private constructor(val version: String, val labels: List<String>) {
    fun render(): ByteArray = buildString {
        append(FORMAT).append('\n')
        append(VERSION_KEY).append(' ').append(version).append('\n')
        labels.forEach { append(it).append('\n') }
    }.toByteArray(Charsets.UTF_8)

    companion object {
        const val FORMAT = "modl-top-level-domains 1"
        const val VERSION_KEY = "version"

        private val HEADER = Regex("^# Version (\\d+), Last Updated .+$")
        private val LABEL = Regex("^[A-Z0-9]([A-Z0-9-]{0,61}[A-Z0-9])?$")

        fun parse(text: String): TopLevelDomainList {
            val lines = text.lines().filter(String::isNotEmpty)
            val header = lines.firstOrNull()?.let(HEADER::matchEntire)
                ?: throw GradleException("The top-level domain list does not start with the IANA version line")
            val labels = sortedSetOf<String>()
            lines.drop(1).forEach { line ->
                if (!LABEL.matches(line)) {
                    throw GradleException("\"$line\" in the top-level domain list is not a domain label")
                }
                val ascii = line.lowercase()
                labels += ascii
                if (ascii.startsWith(Punycode.ACE_PREFIX)) {
                    labels += runCatching { Punycode.decode(ascii.removePrefix(Punycode.ACE_PREFIX)) }
                        .getOrElse { throw GradleException("\"$line\" in the top-level domain list is not valid Punycode", it) }
                }
            }
            if (labels.isEmpty()) {
                throw GradleException("The top-level domain list is empty")
            }
            return TopLevelDomainList(header.groupValues[1], labels.toList())
        }
    }
}
