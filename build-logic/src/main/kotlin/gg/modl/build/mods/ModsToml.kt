package gg.modl.build.mods

import org.gradle.api.GradleException
import java.io.Serializable
import java.util.Arrays

enum class ModsTomlDialect(val packFormat: Int?, private val dependencyKey: String, private val optionalValue: String) {
    NEOFORGE(null, "type", "optional"),
    FORGE(15, "mandatory", "false");

    fun isOptional(dependency: Map<String, String>): Boolean = dependency[dependencyKey] == optionalValue
}

data class ModsTomlDependency(val modId: String, val required: Boolean, val versionRange: String) : Serializable

data class ModsToml(
    val dialect: ModsTomlDialect,
    val loaderVersion: String,
    val license: String,
    val modId: String,
    val version: String,
    val displayName: String,
    val description: String,
    val authors: String,
    val url: String,
    val mixinConfigs: List<String>,
    val dependencies: List<ModsTomlDependency>,
) {
    init {
        require(dialect == ModsTomlDialect.NEOFORGE || mixinConfigs.isEmpty()) { "Forge reads mixin configurations from the jar manifest, not mods.toml" }
    }

    fun write(): String = buildString {
        value("modLoader", MOD_LOADER)
        value("loaderVersion", loaderVersion)
        value("license", license)
        value("issueTrackerURL", "$url/issues")
        appendLine()
        appendLine("[[mods]]")
        value("modId", modId)
        value("version", version)
        value("displayName", displayName)
        value("description", description)
        value("authors", authors)
        value("displayURL", url)
        value("displayTest", DISPLAY_TEST)
        mixinConfigs.forEach {
            appendLine()
            appendLine("[[mixins]]")
            value("config", it)
        }
        dependencies.forEach { dependency ->
            appendLine()
            appendLine("[[dependencies.$modId]]")
            value("modId", dependency.modId)
            when (dialect) {
                ModsTomlDialect.NEOFORGE -> value("type", if (dependency.required) "required" else "optional")
                ModsTomlDialect.FORGE -> appendLine("mandatory = ${dependency.required}")
            }
            value("versionRange", dependency.versionRange)
            value("ordering", "NONE")
            value("side", "SERVER")
        }
    }

    fun packMetadata(): String? = dialect.packFormat?.let { format ->
        "{\n  \"pack\": {\n    \"description\": ${quoted(displayName)},\n    \"pack_format\": $format\n  }\n}\n"
    }

    private fun StringBuilder.value(key: String, text: String) {
        appendLine("$key = ${quoted(text)}")
    }

    companion object {
        const val MOD_LOADER = "javafml"
        const val DISPLAY_TEST = "IGNORE_SERVER_VERSION"
        const val PACK_METADATA = "pack.mcmeta"
        const val ANY_VERSION = "*"
        private val FROM_MINIMUM = Regex("\\[([^,\\[\\]()]+),([^,\\[\\]()]*)\\)")
        private const val BEFORE_EVERY_BETA = "-alpha"

        fun quoted(text: String): String = buildString {
            append('"')
            text.forEach { character ->
                when (character) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    else -> append(character)
                }
            }
            append('"')
        }

        fun exactVersions(versions: List<String>): String = versions.joinToString(",") { "[$it]" }

        fun fromEachMinimum(minimums: List<String>): String {
            require(areInOrder(minimums)) { "the loader builds $minimums do not follow the order of their Minecraft versions" }
            return minimums.mapIndexed { index, minimum ->
                "[$minimum,${minimums.getOrNull(index + 1)?.let { releaseLineOf(it) + BEFORE_EVERY_BETA }.orEmpty()})"
            }.joinToString(",")
        }

        fun minimumsOf(versionRange: String): List<String>? {
            val minimums = FROM_MINIMUM.findAll(versionRange).map { it.groupValues[1] }.toList()
            return minimums.takeIf { it.isNotEmpty() && areInOrder(it) && fromEachMinimum(it) == versionRange }
        }

        private fun releaseLineOf(loaderBuild: String): String = loaderBuild.substringBefore('-').substringBeforeLast('.')

        private fun areInOrder(loaderBuilds: List<String>): Boolean = loaderBuilds.map(::releaseLineOf).zipWithNext().all { (earlier, later) ->
            Arrays.compare(numbersOf(earlier), numbersOf(later)) < 0
        }

        private fun numbersOf(releaseLine: String): IntArray = releaseLine.split('.').map(String::toInt).toIntArray()
    }
}

class ParsedModsToml private constructor(val root: Map<String, String>, val tables: List<Pair<String, Map<String, String>>>) {
    fun tables(name: String): List<Map<String, String>> = tables.filter { it.first == name }.map { it.second }

    companion object {
        private val TABLE = Regex("^\\[\\[([A-Za-z0-9_.-]+)]]$")
        private val ENTRY = Regex("^([A-Za-z][A-Za-z0-9_]*)\\s*=\\s*(.+)$")
        private val STRING = Regex("^\"((?:[^\"\\\\]|\\\\.)*)\"$")

        fun parse(text: String, source: String): ParsedModsToml {
            val root = linkedMapOf<String, String>()
            val tables = mutableListOf<Pair<String, MutableMap<String, String>>>()
            text.lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
                val table = TABLE.matchEntire(line)
                if (table != null) {
                    tables += table.groupValues[1] to linkedMapOf()
                    return@forEach
                }
                val entry = ENTRY.matchEntire(line) ?: throw GradleException("$source: '$line' is neither a table header nor a key and value")
                val target = tables.lastOrNull()?.second ?: root
                target[entry.groupValues[1]] = valueOf(entry.groupValues[2], source)
            }
            return ParsedModsToml(root, tables)
        }

        private fun valueOf(raw: String, source: String): String {
            val text = STRING.matchEntire(raw) ?: return raw.takeIf { it == "true" || it == "false" }
                ?: throw GradleException("$source: the value $raw is not a quoted string or a boolean")
            return text.groupValues[1].replace(Regex("\\\\(.)")) { escaped ->
                when (escaped.groupValues[1]) {
                    "n" -> "\n"
                    else -> escaped.groupValues[1]
                }
            }
        }
    }
}

object ModsTomlChecks {
    private const val SERVER_SIDE = "SERVER"

    fun commonProblems(label: String, toml: ParsedModsToml, expected: ForgeFamilyExpectations): List<String> = buildList {
        if (toml.root["modLoader"] != ModsToml.MOD_LOADER) add("$label must use the ${ModsToml.MOD_LOADER} mod loader")
        val mod = toml.tables("mods").singleOrNull()
        if (mod == null) {
            add("$label must declare exactly one mod")
        } else {
            if (mod["modId"] != expected.modId) add("$label must declare the mod ${expected.modId}")
            if (mod["version"] != expected.version) add("$label version is not ${expected.version}")
        }
        dependencies(toml, expected.modId).values.filter { it["side"] != SERVER_SIDE }.forEach { add("$label dependency ${it["modId"]} must be server side") }
    }

    fun dependencies(toml: ParsedModsToml, modId: String): Map<String?, Map<String, String>> =
        toml.tables("dependencies.$modId").associateBy { it["modId"] }
}
