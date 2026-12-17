package gg.modl.build.release

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class VerifyCompatibilityShims : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val shimList: RegularFileProperty

    @get:Input
    abstract val marker: Property<String>

    @get:Input
    abstract val repositoryPaths: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val repositoryFiles: ConfigurableFileCollection

    @get:Internal
    abstract val repository: DirectoryProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    init {
        group = "verification"
        description = "Fails when a compatibility shim list names a missing file or text, or when a repository file mentions its marker without being listed"
    }

    @TaskAction
    fun verify() {
        val root = repository.get().asFile
        val listFile = shimList.get().asFile
        val listPath = listFile.relativeTo(root).invariantSeparatorsPath
        val shims = CompatibilityShims.parse(listFile.readText(Charsets.UTF_8), listPath)
        val present = repositoryPaths.get().filter { root.resolve(it).isFile }
        val problems = shims.problems(Regex(marker.get()), present) { path -> root.resolve(path).takeIf { it.isFile }?.readBytes() }
        if (problems.isNotEmpty()) {
            throw GradleException("$listPath does not match the repository:\n" + problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText("$listPath lists ${shims.shims.size} shims in ${shims.shims.map { it.path }.distinct().size} files\n")
    }

    fun scan(directory: Directory, providers: ProviderFactory) {
        val git = providers.exec {
            commandLine("git", "ls-files", "-z", "--cached", "--others", "--exclude-standard")
            workingDir = directory.asFile
            isIgnoreExitValue = true
        }
        val paths = git.standardOutput.asText.zip(git.result) { output, result -> trackedPaths(output, result.exitValue) }
        repository.set(directory)
        repositoryPaths.set(paths)
        repositoryFiles.from(paths.map { names -> names.map(directory::file) })
    }

    private companion object {
        fun trackedPaths(gitOutput: String, exitValue: Int): List<String> {
            if (exitValue != 0) throw GradleException("Listing the repository files needs git and a git checkout (git ls-files exited with $exitValue)")
            return gitOutput.split('\u0000').filter(String::isNotEmpty)
        }
    }
}
