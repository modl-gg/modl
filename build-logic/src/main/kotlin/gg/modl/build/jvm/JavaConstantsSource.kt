package gg.modl.build.jvm

import gg.modl.build.jar.ClassPaths

object JavaConstantsSource {
    fun render(className: String, constants: Map<String, String>): String {
        val simpleName = className.substringAfterLast('.')
        return buildString {
            appendLine("package ${className.substringBeforeLast('.')};")
            appendLine()
            appendLine("public final class $simpleName {")
            constants.toSortedMap().forEach { (name, value) -> appendLine("    public static final String $name = ${javaString(value)};") }
            appendLine()
            appendLine("    private $simpleName() {")
            appendLine("    }")
            appendLine("}")
        }
    }

    fun path(className: String): String = ClassPaths.internalName(className) + ".java"

    fun javaString(value: String): String = buildString {
        append('"')
        value.forEach { character ->
            when {
                character == '\\' -> append("\\\\")
                character == '"' -> append("\\\"")
                character == '\n' -> append("\\n")
                character == '\r' -> append("\\r")
                character == '\t' -> append("\\t")
                Character.isISOControl(character) -> append("\\u%04x".format(character.code))
                else -> append(character)
            }
        }
        append('"')
    }
}
