package gg.modl.build.locale

object LocaleParity {
    private val PLACEHOLDER = Regex("\\{([^{}]+)}")

    fun problems(reference: Map<String, String>, translation: Map<String, String>): List<String> =
        (reference.keys + translation.keys).sorted().mapNotNull { path ->
            val expected = reference[path]
            val translated = translation[path]
            when {
                translated == null -> "missing key: $path"
                expected == null -> "unknown key: $path"
                else -> placeholderProblem(path, placeholdersOf(expected), placeholdersOf(translated))
            }
        }

    private fun placeholderProblem(path: String, expected: Set<String>, translated: Set<String>): String? =
        if (expected == translated) null
        else "$path has ${describe(translated)}, but the reference has ${if (expected.isEmpty()) "none" else expected.joinToString(", ")}"

    private fun describe(placeholders: Set<String>): String =
        if (placeholders.isEmpty()) "no placeholders" else "the placeholders ${placeholders.joinToString(", ")}"

    private fun placeholdersOf(text: String): Set<String> = PLACEHOLDER.findAll(text).map { it.value }.toSortedSet()
}
