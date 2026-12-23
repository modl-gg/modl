package gg.modl.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class VerifyIdenticalFiles : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val files: ConfigurableFileCollection

    @get:Input
    abstract val subject: Property<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    init {
        group = "verification"
    }

    @TaskAction
    fun verify() {
        val contents = files.files.sortedBy { it.name }.associate { it.name to it.readText().trim() }
        if (contents.size < 2) {
            throw GradleException("${subject.get()} needs at least two files to compare, not ${contents.keys}")
        }
        if (contents.values.toSet().size > 1) {
            throw GradleException("${subject.get()} differs:\n" + contents.entries.joinToString("\n") { (name, text) -> "  $name: $text" })
        }
        report.get().asFile.writeText("${subject.get()} agrees across ${contents.keys.joinToString(", ")}: ${contents.values.first()}\n")
    }
}
