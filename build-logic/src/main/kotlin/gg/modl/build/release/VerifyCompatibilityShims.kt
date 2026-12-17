package gg.modl.build.release

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class VerifyCompatibilityShims : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val shimLists: ConfigurableFileCollection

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
        description = "Fails when a compatibility shim list <name>-compat.txt names a missing file or text, or when a repository file mentions the name without being listed"
    }

    @TaskAction
    fun verify() {
        val root = repository.get().asFile
        val present = repositoryPaths.get().filter { root.resolve(it).isFile }
        val read = { path: String -> root.resolve(path).takeIf { it.isFile }?.readBytes() }
        val lists = shimLists.files.sortedBy { it.name }
        val problems = mutableListOf<String>()
        val summaries = lists.map { listFile ->
            val listPath = listFile.relativeTo(root).invariantSeparatorsPath
            val shims = CompatibilityShims.parse(listFile.readText(Charsets.UTF_8), listPath)
            val marker = CompatibilityShims.markerOf(CompatibilityShims.nameOf(listFile.name))
            problems += shims.problems(marker, present, read)
            "$listPath lists ${shims.shims.size} shims in ${shims.shims.map { it.path }.distinct().size} files"
        }
        if (problems.isNotEmpty()) {
            throw GradleException("The compatibility shim lists do not match the repository:\n" + problems.joinToString("\n") { "  $it" })
        }
        report.get().asFile.writeText(summaries.ifEmpty { listOf("No compatibility shim lists") }.joinToString("\n", postfix = "\n"))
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
