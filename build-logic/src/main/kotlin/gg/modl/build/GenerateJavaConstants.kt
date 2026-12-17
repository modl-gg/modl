package gg.modl.build

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class GenerateJavaConstants : DefaultTask() {
    @get:Input
    abstract val className: Property<String>

    @get:Input
    abstract val constants: MapProperty<String, String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val qualifiedName = className.get()
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val source = output.resolve("${qualifiedName.replace('.', '/')}.java")
        source.parentFile.mkdirs()
        source.writeText(source(qualifiedName, constants.get()))
    }

    internal companion object {
        fun source(qualifiedName: String, constants: Map<String, String>): String {
            val simpleName = qualifiedName.substringAfterLast('.')
            return buildString {
                appendLine("package ${qualifiedName.substringBeforeLast('.')};")
                appendLine()
                appendLine("public final class $simpleName {")
                constants.toSortedMap().forEach { (name, value) ->
                    appendLine("    public static final String $name = ${javaString(value)};")
                }
                appendLine()
                appendLine("    private $simpleName() {}")
                appendLine("}")
            }
        }

        private fun javaString(value: String): String =
            "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
}
