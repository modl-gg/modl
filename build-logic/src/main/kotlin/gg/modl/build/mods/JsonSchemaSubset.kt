package gg.modl.build.mods

import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import java.math.BigInteger

class JsonSchemaSubset private constructor(private val root: Map<*, *>, private val source: String) {
    init {
        requireKnownKeywords(root)
    }

    fun problems(document: Any?): List<String> = problemsAt(root, document, "")

    private fun requireKnownKeywords(schema: Map<*, *>) {
        val unknown = schema.keys.map(Any?::toString).filterNot(KEYWORDS::contains)
        if (unknown.isNotEmpty()) throw GradleException("$source uses JSON Schema keywords ${unknown.sorted()} that build-logic does not check")
        val additional = schema["additionalProperties"]
        if (additional != null && additional != false) throw GradleException("$source uses additionalProperties other than false, which build-logic does not check")
        schema["type"]?.let { type -> if (type !is String || type !in TYPE_NAMES) throw GradleException("$source uses the JSON Schema type '$type', which build-logic does not check") }
        subschemas(schema).forEach(::requireKnownKeywords)
    }

    private fun subschemas(schema: Map<*, *>): List<Map<*, *>> =
        listOfNotNull(schema["items"]).plus((schema["properties"] as Map<*, *>?).orEmpty().values).plus(schema["oneOf"]?.asSchemas().orEmpty())
            .map { it as? Map<*, *> ?: throw GradleException("$source has a subschema that is not an object") }

    private fun problemsAt(schema: Map<*, *>, value: Any?, path: String): List<String> {
        val branches = schema["oneOf"]
        if (branches != null) return oneOf(branches.asSchemas(), value, path)
        val type = schema["type"] as String?
        if (type != null && !hasType(value, type)) return listOf("${label(path)} is not ${TYPE_NAMES[type] ?: type}")
        val constant = schema["const"]
        if (constant != null && constant != value) return listOf("${label(path)} is '$value', not '$constant'")
        return when (value) {
            is String -> textProblems(schema, value, path)
            is Number -> numberProblems(schema, value, path)
            is List<*> -> listProblems(schema, value, path)
            is Map<*, *> -> objectProblems(schema, value, path)
            else -> emptyList()
        }
    }

    private fun oneOf(branches: List<Map<*, *>>, value: Any?, path: String): List<String> {
        val matching = branches.filter { problemsAt(it, value, path).isEmpty() }
        if (matching.size == 1) return emptyList()
        if (matching.size > 1) return listOf("${label(path)} matches ${matching.size} of its allowed forms instead of one")
        val selected = branches.filter { constantsMatch(it, value) }
        if (selected.size == 1) return problemsAt(selected.single(), value, path)
        return listOf("${label(path)} matches none of its allowed forms (${branches.joinToString("; ") { describe(it) }})")
    }

    private fun constantsMatch(branch: Map<*, *>, value: Any?): Boolean {
        val constants = constants(branch)
        return constants.isNotEmpty() && value is Map<*, *> && constants.all { (name, constant) -> value[name] == constant }
    }

    private fun constants(branch: Map<*, *>): Map<String, Any> =
        (branch["properties"] as Map<*, *>?).orEmpty().entries
            .mapNotNull { (name, property) -> (property as Map<*, *>)["const"]?.let { name.toString() to it } }
            .toMap()

    private fun describe(branch: Map<*, *>): String =
        constants(branch).entries.joinToString(", ") { (name, constant) -> "$name '$constant'" }.ifEmpty { branch["type"].toString() }

    private fun textProblems(schema: Map<*, *>, value: String, path: String): List<String> {
        val problems = mutableListOf<String>()
        val minLength = schema["minLength"] as Number?
        if (minLength != null && value.codePointCount(0, value.length) < minLength.toInt()) problems += "${label(path)} is shorter than ${minLength.toInt()} characters"
        val pattern = schema["pattern"] as String?
        if (pattern != null && !ecmaScriptRegex(pattern).containsMatchIn(value)) problems += "${label(path)} '$value' does not match $pattern"
        return problems
    }

    private fun ecmaScriptRegex(pattern: String): Regex {
        val translated = StringBuilder()
        var escaped = false
        var inClass = false
        for (character in pattern) {
            when {
                escaped -> translated.append(character).also { escaped = false }
                character == '\\' -> translated.append(character).also { escaped = true }
                inClass -> translated.append(character).also { inClass = character != ']' }
                character == '[' -> translated.append(character).also { inClass = true }
                character == '$' -> translated.append(END_OF_INPUT)
                else -> translated.append(character)
            }
        }
        return Regex(translated.toString())
    }

    private fun numberProblems(schema: Map<*, *>, value: Number, path: String): List<String> {
        val problems = mutableListOf<String>()
        val minimum = schema["minimum"] as Number?
        if (minimum != null && value.toDouble() < minimum.toDouble()) problems += "${label(path)} is $value, below $minimum"
        val maximum = schema["maximum"] as Number?
        if (maximum != null && value.toDouble() > maximum.toDouble()) problems += "${label(path)} is $value, above $maximum"
        return problems
    }

    private fun listProblems(schema: Map<*, *>, value: List<*>, path: String): List<String> {
        val problems = mutableListOf<String>()
        val minItems = schema["minItems"] as Number?
        if (minItems != null && value.size < minItems.toInt()) problems += "${label(path)} has fewer than ${minItems.toInt()} entries"
        val items = schema["items"] as Map<*, *>?
        if (items != null) value.forEachIndexed { index, item -> problems += problemsAt(items, item, "$path[$index]") }
        return problems
    }

    private fun objectProblems(schema: Map<*, *>, value: Map<*, *>, path: String): List<String> {
        val properties = (schema["properties"] as Map<*, *>?).orEmpty()
        val problems = mutableListOf<String>()
        (schema["required"] as List<*>?).orEmpty().map(Any?::toString).filterNot(value::containsKey).forEach { problems += "${label(path)} has no $it" }
        if (schema["additionalProperties"] == false) value.keys.map(Any?::toString).filterNot(properties::containsKey).forEach { problems += "${label(path)} has the unknown field $it" }
        properties.forEach { (name, property) ->
            if (value.containsKey(name)) problems += problemsAt(property as Map<*, *>, value[name], if (path.isEmpty()) name.toString() else "$path.$name")
        }
        return problems
    }

    private fun label(path: String): String = path.ifEmpty { "the document" }

    private fun hasType(value: Any?, type: String): Boolean = when (type) {
        "object" -> value is Map<*, *>
        "array" -> value is List<*>
        "string" -> value is String
        "integer" -> value is Int || value is Long || value is BigInteger
        else -> value is Boolean
    }

    private fun Any.asSchemas(): List<Map<*, *>> =
        (this as? List<*>)?.map { it as? Map<*, *> ?: throw GradleException("$source has a oneOf entry that is not a schema") }
            ?: throw GradleException("$source has a oneOf that is not a list")

    companion object {
        private const val END_OF_INPUT = "\\z"
        private val KEYWORDS = setOf(
            "\$schema", "type", "const", "oneOf", "properties", "required", "additionalProperties",
            "items", "minItems", "pattern", "minLength", "minimum", "maximum",
        )
        private val TYPE_NAMES = mapOf(
            "object" to "an object", "array" to "a list", "string" to "text", "integer" to "a whole number", "boolean" to "true or false",
        )

        fun parse(schemaText: String, source: String): JsonSchemaSubset {
            val root = JsonSlurper().parseText(schemaText) as? Map<*, *> ?: throw GradleException("$source is not a JSON Schema object")
            return JsonSchemaSubset(root, source)
        }
    }
}
