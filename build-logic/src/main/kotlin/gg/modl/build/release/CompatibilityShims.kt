package gg.modl.build.release

import org.gradle.api.GradleException

data class CompatibilityShim(val path: String, val text: String?)

class CompatibilityShims private constructor(private val listPath: String, val shims: List<CompatibilityShim>) {
    fun problems(marker: Regex, repositoryPaths: Collection<String>, read: (String) -> ByteArray?): List<String> {
        val present = repositoryPaths.toSet()
        val problems = mutableListOf<String>()
        shims.filterNot { it.path in present }.map { it.path }.distinct().forEach { problems += "$listPath names $it, which is not in the repository" }
        shims.filter { it.path in present && it.text != null }.forEach { shim ->
            val content = read(shim.path)?.toString(Charsets.UTF_8)
            if (content == null || !content.contains(shim.text.orEmpty())) problems += "${shim.path} no longer contains '${shim.text}'"
        }
        val listed = shims.map { it.path }.toSet()
        repositoryPaths.sorted().filterNot { it == listPath || it in listed || isLockfile(it) }.forEach { path ->
            val mention = marker.find(path)?.value ?: read(path)?.takeUnless(::isBinary)?.toString(Charsets.UTF_8)?.let { marker.find(it)?.value }
            if (mention != null) problems += "$path mentions '$mention' but $listPath does not list it"
        }
        return problems
    }

    private fun isBinary(content: ByteArray): Boolean = content.take(BINARY_SNIFF_BYTES).contains(0)

    companion object {
        const val LIST_SUFFIX = "-compat.txt"
        private val SHIM_NAME = Regex("[a-z][a-z0-9]*")
        private val LOCKFILE_NAMES = listOf("package-lock.json")
        private const val LOCK_EXTENSION = ".lock"
        private const val BINARY_SNIFF_BYTES = 8000

        fun isLockfile(path: String): Boolean = LOCKFILE_NAMES.any { path == it || path.endsWith("/$it") } || path.endsWith(LOCK_EXTENSION)

        fun listNameOf(repositoryPath: String): String? {
            val fileName = repositoryPath.removePrefix("${ReleasePolicy.DIRECTORY}/")
            if (fileName == repositoryPath || '/' in fileName || !fileName.endsWith(LIST_SUFFIX)) return null
            return fileName.removeSuffix(LIST_SUFFIX)
        }

        fun listedPaths(text: String): List<String> = text.lines().filter(String::isNotBlank).map { it.trim().substringBefore(' ') }

        fun nameOf(listFileName: String): String {
            val name = listFileName.removeSuffix(LIST_SUFFIX)
            if (name == listFileName || !SHIM_NAME.matches(name)) {
                throw GradleException("A compatibility shim list is named <name>$LIST_SUFFIX where the name is lowercase letters and digits starting with a letter, not $listFileName")
            }
            return name
        }

        fun markerOf(name: String): Regex {
            val capitalized = name.replaceFirstChar(Char::uppercaseChar)
            val upper = name.uppercase()
            return Regex("(?<![A-Za-z0-9])$name(?![a-z0-9])|(?<![A-Z])$capitalized(?![a-z0-9])|(?<![A-Za-z0-9])$upper(?![a-z0-9])")
        }

        fun parse(text: String, listPath: String): CompatibilityShims {
            val shims = text.lines().filter(String::isNotBlank).map { line ->
                if (line != line.trim()) throw GradleException("$listPath has a line with leading or trailing spaces: '$line'")
                val separator = line.indexOf(' ')
                if (separator < 0) CompatibilityShim(line, null) else CompatibilityShim(line.substring(0, separator), line.substring(separator + 1))
            }
            val repeated = shims.groupBy { it }.filterValues { it.size > 1 }.keys
            if (repeated.isNotEmpty()) throw GradleException("$listPath lists ${repeated.joinToString { "'${it.path} ${it.text.orEmpty()}'".trimEnd() }} more than once")
            return CompatibilityShims(listPath, shims)
        }
    }
}
