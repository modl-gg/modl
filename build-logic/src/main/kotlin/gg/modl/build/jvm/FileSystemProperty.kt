package gg.modl.build.jvm

import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.CommandLineArgumentProvider

class FileSystemProperty(
    @get:Input val name: String,
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val file: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf("-D$name=${file.get().asFile.absolutePath}")
}
