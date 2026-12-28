package gg.modl.build.requirements

import java.io.Serializable

sealed interface PluginRequirement : Serializable {
    val server: String
    val name: String
    val line: String

    data class Needs(override val server: String, override val name: String, val minimum: String) : PluginRequirement {
        init {
            requireToken(server)
            requireToken(name)
            requireComparable(name, minimum, MINIMUM_VERSION)
        }

        override val line: String
            get() = "$KEYWORD $server $name $minimum"

        companion object {
            const val KEYWORD = "needs"
        }
    }

    data class Breaks(override val server: String, override val name: String, val from: String, val to: String) : PluginRequirement {
        init {
            requireToken(server)
            requireToken(name)
            requireComparable(name, from, NUMERIC_VERSION)
            requireComparable(name, to, NUMERIC_VERSION)
        }

        override val line: String
            get() = "$KEYWORD $server $name $from $to"

        companion object {
            const val KEYWORD = "breaks"
            private const val FIRST_VERSION = "0"
            private val INCLUSIVE_RANGE = Regex("(?:>=([0-9.]+) )?<=([0-9.]+)")

            fun of(server: String, name: String, range: String): Breaks {
                val bounds = requireNotNull(INCLUSIVE_RANGE.matchEntire(range)) {
                    "$server breaks $name '$range', but ${PluginRequirements.FILE_NAME} holds only '>=<from> <=<to>' and '<=<to>'"
                }
                return Breaks(server, name, bounds.groupValues[1].ifEmpty { FIRST_VERSION }, bounds.groupValues[2])
            }
        }
    }

    companion object {
        private val TOKEN = Regex("\\S+")
        private val NUMERIC_VERSION = Regex("[0-9]+(?:\\.[0-9]+)*")
        private val MINIMUM_VERSION = Regex("${NUMERIC_VERSION.pattern}(?:-beta)?")

        private fun requireToken(text: String) {
            require(TOKEN.matches(text)) { "'$text' does not fit in ${PluginRequirements.FILE_NAME}, which separates its fields by spaces" }
        }

        private fun requireComparable(name: String, version: String, format: Regex) {
            require(format.matches(version)) {
                "$name '$version' does not fit in ${PluginRequirements.FILE_NAME}; a running modl compares only the numbers of a version and whether it is a beta"
            }
        }

        fun parse(line: String): PluginRequirement {
            val fields = line.split(' ')
            return when {
                fields.size == 4 && fields[0] == Needs.KEYWORD -> Needs(fields[1], fields[2], fields[3])
                fields.size == 5 && fields[0] == Breaks.KEYWORD -> Breaks(fields[1], fields[2], fields[3], fields[4])
                else -> throw IllegalArgumentException("Malformed line in ${PluginRequirements.FILE_NAME}: '$line'")
            }
        }
    }
}
