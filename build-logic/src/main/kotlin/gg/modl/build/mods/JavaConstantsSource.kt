package gg.modl.build.mods

object JavaConstantsSource {
    fun render(className: String, constants: Map<String, String>): String {
        val simpleName = className.substringAfterLast('.')
        return buildString {
            appendLine("package ${className.substringBeforeLast('.')};")
            appendLine()
            appendLine("public final class $simpleName {")
            constants.forEach { (name, value) -> appendLine("    public static final String $name = ${ModsToml.quoted(value)};") }
            appendLine()
            appendLine("    private $simpleName() {")
            appendLine("    }")
            appendLine("}")
        }
    }

    fun path(className: String): String = className.replace('.', '/') + ".java"
}
