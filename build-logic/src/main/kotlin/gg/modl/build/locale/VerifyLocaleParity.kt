package gg.modl.build.locale

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.yaml.snakeyaml.constructor.DuplicateKeyException
import java.io.File

@CacheableTask
abstract class VerifyLocaleParity : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val localeDirectory: DirectoryProperty

    @get:Input
    abstract val referenceLocale: Property<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val localeFiles = localeDirectory.get().asFile
        val referenceName = referenceLocale.get()
        val problems = StringBuilder()
        val reference = leavesOf(localeFiles.resolve(referenceName), problems)

        localeFiles.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".yml") && it.name != referenceName }
            .sortedBy { it.name }
            .forEach { file ->
                val translation = leavesOf(file, problems) ?: return@forEach
                if (reference == null) return@forEach
                val differences = LocaleParity.problems(reference, translation)
                if (differences.isEmpty()) return@forEach

                problems.appendLine("  ${file.name}:")
                differences.forEach { problems.appendLine("    $it") }
            }

        if (problems.isNotEmpty()) {
            throw GradleException("Locale files are not in parity with $referenceName:\n$problems")
        }
        report.get().asFile.writeText("${reference.orEmpty().size} keys and their placeholders verified against $referenceName\n")
    }

    private fun leavesOf(file: File, problems: StringBuilder): Map<String, String>? =
        try {
            LocaleKeys.leavesOf(file.readText(Charsets.UTF_8))
        } catch (duplicate: DuplicateKeyException) {
            val line = duplicate.problemMark?.let { " on line ${it.line + 1}" }.orEmpty()
            problems.appendLine("  ${file.name}:")
            problems.appendLine("    ${duplicate.problem}$line")
            null
        }
}
