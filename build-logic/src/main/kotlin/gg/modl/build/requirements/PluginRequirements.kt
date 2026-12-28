package gg.modl.build.requirements

data class PluginRequirements(val requirements: List<PluginRequirement>) {
    init {
        require(requirements.isNotEmpty()) { "$FILE_NAME names no server" }
        val repeated = requirements.groupBy(PluginRequirement::line).filterValues { it.size > 1 }.keys
        require(repeated.isEmpty()) { "$FILE_NAME repeats $repeated" }
    }

    fun write(): String = (listOf(HEADER) + requirements.map(PluginRequirement::line)).joinToString("") { "$it\n" }
        .also { requireReadable(it) }

    companion object {
        const val DIRECTORY = "modl-update"
        const val FILE_NAME = "requirements.txt"
        const val ENTRY = "$DIRECTORY/$FILE_NAME"
        const val HEADER = "modl-plugin-requirements 1"
        const val MAX_BYTES = 16 * 1024
        const val JAVA = "java"
        const val PACKET_EVENTS = "packetevents"

        fun parse(text: String): PluginRequirements {
            requireReadable(text)
            require(text.startsWith("$HEADER\n") && text.endsWith("\n")) { "$FILE_NAME is not a \"$HEADER\" file" }
            return PluginRequirements(text.removeSuffix("\n").split("\n").drop(1).map(PluginRequirement::parse))
        }

        private fun requireReadable(text: String) {
            val size = text.toByteArray().size
            require(size <= MAX_BYTES) { "$FILE_NAME has $size bytes; a running modl reads at most $MAX_BYTES" }
        }
    }
}
