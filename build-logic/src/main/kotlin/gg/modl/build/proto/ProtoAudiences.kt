package gg.modl.build.proto

import org.gradle.api.GradleException

class ProtoAudiences private constructor(val wireFiles: Set<String>) {
    fun of(protoFile: String): ProtoAudience =
        if (!protoFile.startsWith(OWN_ROOT) || protoFile in wireFiles) ProtoAudience.WIRE else ProtoAudience.PANEL

    fun problems(sources: Map<String, String>): List<String> {
        val missing = wireFiles.sorted().filterNot(sources::containsKey).map { "$WIRE_FILES names $it, which does not exist" }
        val panelImports = wireFiles.sorted().filter(sources::containsKey).flatMap { file ->
            importsOf(sources.getValue(file)).filter { of(it) == ProtoAudience.PANEL }
                .map { "the wire file $file imports $it, which is not listed in $WIRE_FILES" }
        }
        return missing + panelImports
    }

    companion object {
        const val WIRE_FILES = "proto/wire-files.txt"
        const val PROTO_SOURCES = "proto/proto"
        const val GENERATED_JAVA = "proto/gen/java"
        const val OWN_ROOT = "modl/"
        const val PANEL_SUFFIX = "_panel.proto"

        private val IMPORT = Regex("""^import\s+(?:public\s+|weak\s+)?"([^"]+)"\s*;""")
        private val SOURCE = Regex("""^// source: (\S+)$""")
        private const val SOURCE_HEADER_LINES = 5

        fun parse(text: String): ProtoAudiences {
            val entries = text.lines().map(String::trim).filter(String::isNotEmpty)
            val duplicates = entries.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (duplicates.isNotEmpty()) throw GradleException("$WIRE_FILES lists ${duplicates.sorted()} more than once")
            val foreign = entries.filterNot { it.startsWith(OWN_ROOT) && it.endsWith(".proto") }
            if (foreign.isNotEmpty()) throw GradleException("$WIRE_FILES lists $foreign, which are not modl proto files")
            val panelNamed = entries.filter { it.endsWith(PANEL_SUFFIX) }
            if (panelNamed.isNotEmpty()) throw GradleException("$WIRE_FILES lists $panelNamed, whose $PANEL_SUFFIX name marks them as panel files")
            return ProtoAudiences(entries.toSet())
        }

        fun importsOf(protoSource: String): List<String> =
            protoSource.lineSequence().mapNotNull { IMPORT.find(it.trim())?.groupValues?.get(1) }.toList()

        fun generatedSourceOf(headerLines: Sequence<String>): String? =
            headerLines.take(SOURCE_HEADER_LINES).firstNotNullOfOrNull { SOURCE.find(it)?.groupValues?.get(1) }
    }
}
