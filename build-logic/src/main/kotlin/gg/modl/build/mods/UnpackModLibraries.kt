package gg.modl.build.mods

import gg.modl.build.jar.ClassPaths
import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.Provider
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File
import javax.inject.Inject

@CacheableTask
abstract class UnpackModLibraries @Inject constructor(
    private val archives: ArchiveOperations,
    private val files: FileSystemOperations,
) : DefaultTask() {
    @get:Classpath
    abstract val libraries: ConfigurableFileCollection

    @get:Input
    abstract val excludedClasses: SetProperty<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun unpack() {
        val roots = libraries.files.map { if (it.isDirectory) it else archives.zipTree(it) }
        files.sync {
            from(roots)
            into(outputDirectory)
            exclude(EXCLUDED)
            exclude(excludedClasses.get().map(ClassPaths::classEntry))
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        }
    }

    companion object {
        fun librariesBesides(libraries: Provider<out Configuration>, game: Provider<out Configuration>): Provider<List<File>> {
            val provided = game.flatMap { it.incoming.artifacts.resolvedArtifacts }.map { artifacts -> artifacts.mapNotNull(::moduleOf).toSet() }
            return libraries.flatMap { it.incoming.artifacts.resolvedArtifacts }.zip(provided) { artifacts, gameModules ->
                artifacts.filter { moduleOf(it) !in gameModules }.map { it.file }
            }
        }

        private fun moduleOf(artifact: ResolvedArtifactResult): String? =
            (artifact.id.componentIdentifier as? ModuleComponentIdentifier)?.moduleIdentifier?.toString()

        private val EXCLUDED = listOf("module-info.class", "META-INF/versions/*/module-info.class", "META-INF/MANIFEST.MF", "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA")
    }
}
