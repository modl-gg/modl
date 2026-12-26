package gg.modl.build.release

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Provider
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
    abstract val searchedPaths: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val searchedFiles: ConfigurableFileCollection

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
        val present = searchedPaths.get().filter { root.resolve(it).isFile }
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
        val tracked = git(directory, providers, listOf("ls-files", "-z", "--cached", "--others", "--exclude-standard"), noMatchAllowed = false)
        val present = tracked.map { paths -> paths.filter { directory.file(it).asFile.isFile } }
        val names = present.map { paths -> paths.mapNotNull(CompatibilityShims::listNameOf).sorted() }
        val mentioning = names.flatMap { listNames ->
            if (listNames.isEmpty()) {
                providers.provider { emptyList<String>() }
            } else {
                val patterns = listNames.flatMap { listOf("-e", it) }
                git(directory, providers, listOf("grep", "-l", "-z", "-I", "-i", "-F", "--untracked") + patterns, noMatchAllowed = true)
            }
        }
        val searched = present.zip(mentioning) { paths, grepped ->
            val listNames = paths.mapNotNull(CompatibilityShims::listNameOf)
            val listed = paths.filter { CompatibilityShims.listNameOf(it) != null }
                .flatMap { CompatibilityShims.listedPaths(directory.file(it).asFile.readText(Charsets.UTF_8)) }
                .toSet()
            val named = paths.filter { path -> listNames.any { path.contains(it, ignoreCase = true) } }
            (paths.filter { it in listed } + named + grepped).distinct().sorted()
        }
        repository.set(directory)
        searchedPaths.set(searched)
        searchedFiles.from(searched.map { paths -> paths.map(directory::file) })
    }

    private companion object {
        fun git(directory: Directory, providers: ProviderFactory, arguments: List<String>, noMatchAllowed: Boolean): Provider<List<String>> {
            val git = providers.exec {
                commandLine(listOf("git") + arguments)
                workingDir = directory.asFile
                isIgnoreExitValue = true
            }
            return git.standardOutput.asText.zip(git.result) { output, result ->
                val exitValue = result.exitValue
                when {
                    exitValue == 0 -> output.split('\u0000').filter(String::isNotEmpty)
                    exitValue == 1 && noMatchAllowed -> emptyList()
                    else -> throw GradleException("Listing the repository files needs git and a git checkout (git ${arguments.first()} exited with $exitValue)")
                }
            }
        }
    }
}
